package me.towdium.jecharacters.config;

import me.towdium.jecharacters.config.core.JechConfigData;
import me.towdium.jecharacters.config.core.KeyboardPreset;
import me.towdium.jecharacters.config.core.PolyphonePolicy;
import me.towdium.jecharacters.config.io.AtomicFileIO;
import me.towdium.jecharacters.config.io.JsoncParser;
import me.towdium.jecharacters.config.spi.InMemoryConfigBackend;
import me.towdium.jecharacters.config.spi.JechConfigCoordinator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JechConfigCoordinatorTest {

    @TempDir
    Path tempDir;

    @Test
    void buffersPreLoadWritesUntilBackendReadyAndFlushesAutomatically() {
        InMemoryConfigBackend backend = new InMemoryConfigBackend(tempDir, false);
        JechConfigCoordinator coordinator = new JechConfigCoordinator(backend);
        coordinator.initialize();

        assertFalse(backend.isReady());
        assertEquals(JechConfigData.defaults(), coordinator.current());

        // Write before Forge/NeoForge ModConfigEvent.Loading fires
        coordinator.updateCore(b -> b.keyboard(KeyboardPreset.XIAOHE).enableQuote(true));
        assertEquals(KeyboardPreset.XIAOHE, coordinator.current().keyboard());
        assertEquals(KeyboardPreset.QUANPIN, backend.read().keyboard()); // not written yet

        // Backend becomes ready (simulating ModConfigEvent.Loading)
        backend.simulateReady(JechConfigData.defaults());

        // Buffered write was flushed cleanly to backend!
        assertEquals(KeyboardPreset.XIAOHE, backend.read().keyboard());
        assertTrue(backend.read().enableQuote());
        assertEquals(KeyboardPreset.XIAOHE, coordinator.current().keyboard());
    }

    @Test
    void suppressesSelfReloadEchoesAndHandlesGenuineExternalReloads() {
        InMemoryConfigBackend backend = new InMemoryConfigBackend(tempDir, true);
        JechConfigCoordinator coordinator = new JechConfigCoordinator(backend);
        AtomicInteger notifications = new AtomicInteger(0);
        coordinator.addListener((core, ext) -> notifications.incrementAndGet());
        coordinator.initialize();
        assertEquals(1, notifications.get());

        // Save via coordinator -> 1 notification
        JechConfigData saved = coordinator.updateCore(b -> b.keyboard(KeyboardPreset.MICROSOFT));
        assertEquals(2, notifications.get());

        // Simulate immediate NightConfig echo with identical data -> suppressed!
        backend.simulateExternalEdit(saved);
        assertEquals(2, notifications.get());

        // Genuine external edit with different value -> delivered!
        backend.simulateExternalEdit(saved.toBuilder().keyboard(KeyboardPreset.DAQIAN).build());
        assertEquals(3, notifications.get());
        assertEquals(KeyboardPreset.DAQIAN, coordinator.current().keyboard());
    }

    @Test
    void migratesLegacyScalarsFromShuangpinJsonIntoPrimaryBackendOnce() throws Exception {
        Path spFile = tempDir.resolve("jecharacters-shuangpin.json");
        String legacySp = "{\n"
                + "  \"useCustomShuangpin\": true,\n"
                + "  \"activeCustomShuangpinId\": \"custom-1\",\n"
                + "  \"polyphoneMode\": \"PRECISE\",\n"
                + "  \"extendedFuzzy\": { \"l2n\": true, \"f2h\": true },\n"
                + "  \"ui\": { \"themeId\": \"ore-light\", \"reducedMotion\": true, \"soundEnabled\": false },\n"
                + "  \"customSchemes\": [ { \"id\": \"custom-1\", \"name\": \"My Layout\" } ]\n"
                + "}\n";
        AtomicFileIO.writeUtf8Atomic(spFile, legacySp);

        InMemoryConfigBackend backend = new InMemoryConfigBackend(tempDir, true);
        JechConfigCoordinator coordinator = new JechConfigCoordinator(backend);
        coordinator.initialize();

        JechConfigData current = coordinator.current();
        assertTrue(current.useCustomShuangpin());
        assertEquals("custom-1", current.activeCustomShuangpinId());
        assertEquals(PolyphonePolicy.PRECISE, current.polyphoneMode());
        assertTrue(current.enableFL2n());
        assertTrue(current.enableFF2h());
        assertEquals(JechConfigData.THEME_LIGHT, current.uiThemeId());
        assertTrue(current.uiReducedMotion());
        assertFalse(current.uiSoundEnabled());
        assertEquals(current, backend.read());

        // Legacy scalar keys were cleaned out of jecharacters-shuangpin.json while keeping customSchemes
        Map<String, Object> upgradedSp = JsoncParser.parseObject(AtomicFileIO.readUtf8(spFile));
        assertEquals(2L, upgradedSp.get("schemaVersion"));
        assertFalse(upgradedSp.containsKey("extendedFuzzy"));
        assertTrue(upgradedSp.containsKey("customSchemes"));
    }

    @Test
    void fallsBackGracefullyWhenActiveCustomShuangpinIdDoesNotExist() {
        InMemoryConfigBackend backend = new InMemoryConfigBackend(tempDir, true);
        JechConfigCoordinator coordinator = new JechConfigCoordinator(backend);
        coordinator.initialize();

        JechConfigData result = coordinator.commitAll(
                JechConfigData.builder()
                        .keyboard(KeyboardPreset.ZIRANMA)
                        .useCustomShuangpin(true)
                        .activeCustomShuangpinId("deleted-scheme")
                        .build(),
                Collections.<String>emptyList(),
                Collections.<String>emptyList(),
                "",
                false,
                "",
                false
        );

        assertFalse(result.useCustomShuangpin(), "Missing custom scheme should safely fall back to built-in keyboard");
        assertEquals(KeyboardPreset.ZIRANMA, result.keyboard());
    }

    @Test
    void isolatesThrowingListenersSoOtherListenersStillRun() {
        InMemoryConfigBackend backend = new InMemoryConfigBackend(tempDir, true);
        JechConfigCoordinator coordinator = new JechConfigCoordinator(backend);
        AtomicInteger goodListenerCalls = new AtomicInteger(0);
        coordinator.addListener((c, e) -> {
            throw new RuntimeException("Simulated listener bug");
        });
        coordinator.addListener((c, e) -> goodListenerCalls.incrementAndGet());

        coordinator.initialize();
        coordinator.updateCore(b -> b.enableVerbose(true));
        assertEquals(2, goodListenerCalls.get());
    }
}
