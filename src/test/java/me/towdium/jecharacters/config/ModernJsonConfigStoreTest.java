package me.towdium.jecharacters.config;

import me.towdium.jecharacters.config.core.ConfigDiagnostics;
import me.towdium.jecharacters.config.core.JechConfigData;
import me.towdium.jecharacters.config.core.KeyboardPreset;
import me.towdium.jecharacters.config.core.PolyphonePolicy;
import me.towdium.jecharacters.config.fabric.ModernJsonConfigStore;
import me.towdium.jecharacters.config.io.AtomicFileIO;
import me.towdium.jecharacters.config.io.JsoncParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModernJsonConfigStoreTest {

    @TempDir
    Path tempDir;

    @Test
    void createsCleanV2DefaultsWhenMissing() throws Exception {
        Path file = tempDir.resolve("jecharacters.json");
        ModernJsonConfigStore store = new ModernJsonConfigStore(file, false, 100L);
        JechConfigData data = store.load();

        assertEquals(JechConfigData.defaults(), data);
        assertTrue(Files.isRegularFile(file));

        Map<String, Object> parsed = JsoncParser.parseObject(AtomicFileIO.readUtf8(file));
        assertEquals(2L, parsed.get("schemaVersion"));
        @SuppressWarnings("unchecked")
        Map<String, Object> general = (Map<String, Object>) parsed.get("general");
        assertEquals(Boolean.TRUE, general.get("enableFZh2z")); // real JSON boolean, not string
        assertEquals("QUANPIN", general.get("enumKeyboard"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void migratesLegacySimpleJsonConfigV1AndPreservesUnknownKeys() throws Exception {
        Path file = tempDir.resolve("jecharacters.json");
        String legacyV1 = "{\n"
                + "  \"general\": {\n"
                + "    \"EnumKeyboard\": \"flypy\",\n"
                + "    \"EnableFZh2z\": \"false\",\n"
                + "    \"EnableFSh2s\": \"true\",\n"
                + "    \"EnableQuote\": \"true\",\n"
                + "    \"customModpackFlag\": 123\n"
                + "  },\n"
                + "  \"utilities\": {\n"
                + "    \"EnableVerbose\": \"true\"\n"
                + "  },\n"
                + "  \"externalToolMetadata\": \"keep-me\"\n"
                + "}\n";
        AtomicFileIO.writeUtf8Atomic(file, legacyV1);

        ModernJsonConfigStore store = new ModernJsonConfigStore(file, false, 100L);
        JechConfigData data = store.load();

        assertEquals(KeyboardPreset.XIAOHE, data.keyboard());
        assertFalse(data.enableFZh2z());
        assertTrue(data.enableFSh2s());
        assertTrue(data.enableQuote());
        assertTrue(data.enableChat()); // missing key filled with default instead of crashing!
        assertTrue(data.enableVerbose());
        assertTrue(store.diagnostics().migratedFromLegacy());

        // Verify rewritten v2 has real booleans, no duplicate PascalCase keys, and unknown keys preserved
        Map<String, Object> rewritten = JsoncParser.parseObject(AtomicFileIO.readUtf8(file));
        assertEquals(2L, rewritten.get("schemaVersion"));
        assertEquals("keep-me", rewritten.get("externalToolMetadata"));
        Map<String, Object> general = (Map<String, Object>) rewritten.get("general");
        assertEquals("XIAOHE", general.get("enumKeyboard"));
        assertFalse(general.containsKey("EnumKeyboard"));
        assertEquals(Boolean.FALSE, general.get("enableFZh2z"));
        assertEquals(123L, general.get("customModpackFlag"));
    }

    @Test
    void recoversPerFieldInvalidTypesWithoutLosingValidSiblings() throws Exception {
        Path file = tempDir.resolve("jecharacters.json");
        String partialBad = "{\n"
                + "  \"schemaVersion\": 2,\n"
                + "  \"general\": {\n"
                + "    \"enumKeyboard\": \"NOT_A_REAL_KEYBOARD\",\n"
                + "    \"enableFZh2z\": [1, 2, 3],\n"
                + "    \"enableQuote\": true\n"
                + "  },\n"
                + "  \"extendedFuzzy\": {\n"
                + "    \"enableFL2n\": true,\n"
                + "    \"polyphoneMode\": \"INVALID_MODE\"\n"
                + "  },\n"
                + "  \"ui\": {\n"
                + "    \"themeId\": \"neon-pink\",\n"
                + "    \"reducedMotion\": true\n"
                + "  }\n"
                + "}\n";
        AtomicFileIO.writeUtf8Atomic(file, partialBad);

        ModernJsonConfigStore store = new ModernJsonConfigStore(file, false, 100L);
        JechConfigData data = store.load();

        assertEquals(KeyboardPreset.QUANPIN, data.keyboard()); // invalid -> default
        assertTrue(data.enableFZh2z()); // invalid array -> default true
        assertTrue(data.enableQuote()); // valid preserved!
        assertTrue(data.enableFL2n()); // valid preserved!
        assertEquals(PolyphonePolicy.ANY, data.polyphoneMode()); // invalid -> default
        assertEquals(JechConfigData.THEME_DARK, data.uiThemeId()); // invalid -> default
        assertTrue(data.uiReducedMotion()); // valid preserved!
        assertFalse(store.diagnostics().warnings().isEmpty());
        assertFalse(store.diagnostics().recoveredFromCorruption());
    }

    @Test
    void backsUpCorruptFileAndRegeneratesValidDefaults() throws Exception {
        Path file = tempDir.resolve("jecharacters.json");
        AtomicFileIO.writeUtf8Atomic(file, "{ \"general\": { broken json ...");

        ModernJsonConfigStore store = new ModernJsonConfigStore(file, false, 100L);
        JechConfigData data = store.load();

        assertEquals(JechConfigData.defaults(), data);
        ConfigDiagnostics diag = store.diagnostics();
        assertTrue(diag.recoveredFromCorruption());
        assertNotNull(diag.lastBackupPath());
        assertTrue(Files.isRegularFile(diag.lastBackupPath()));
        assertTrue(AtomicFileIO.readUtf8(diag.lastBackupPath()).contains("broken json"));

        // Regenerated file is clean and parseable
        Map<String, Object> regenerated = JsoncParser.parseObject(AtomicFileIO.readUtf8(file));
        assertEquals(2L, regenerated.get("schemaVersion"));
    }

    @Test
    void hotReloadWatcherDetectsExternalEditAndSuppressesSelfWrites() throws Exception {
        Path file = tempDir.resolve("jecharacters.json");
        ModernJsonConfigStore store = new ModernJsonConfigStore(file, true, 100L);
        AtomicInteger externalEvents = new AtomicInteger(0);
        CountDownLatch externalLatch = new CountDownLatch(1);
        try {
            store.load();
            store.startWatching(() -> {
                externalEvents.incrementAndGet();
                store.load();
                externalLatch.countDown();
            });

            // Self-write must NOT trigger external reload callback
            store.save(JechConfigData.builder().keyboard(KeyboardPreset.MICROSOFT).build());
            Thread.sleep(350L);
            assertEquals(0, externalEvents.get(), "Self-save should not fire external reload");

            // External edit on disk SHOULD trigger reload
            String externallyEdited = "{\n"
                    + "  \"schemaVersion\": 2,\n"
                    + "  \"general\": {\n"
                    + "    \"enumKeyboard\": \"ZIRANMA\",\n"
                    + "    \"enableQuote\": true\n"
                    + "  }\n"
                    + "}\n";
            AtomicFileIO.writeUtf8Atomic(file, externallyEdited);

            assertTrue(externalLatch.await(5, TimeUnit.SECONDS), "Expected watcher to notice external edit");
            assertEquals(KeyboardPreset.ZIRANMA, store.current().keyboard());
            assertTrue(store.current().enableQuote());
        } finally {
            store.close();
        }
    }
}
