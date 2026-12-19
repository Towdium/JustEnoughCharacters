package me.towdium.jecharacters.probe.analyzer;

import me.towdium.jecharacters.probe.asm.ProbeClassTransformer;
import me.towdium.jecharacters.probe.asm.ProbeTransformLog;
import me.towdium.jecharacters.probe.model.ProbeManifest;
import me.towdium.jecharacters.probe.model.ProbeManifest.ProbeCandidate;
import me.towdium.jecharacters.probe.runtime.PinyinMatcher;
import me.towdium.jecharacters.probe.runtime.ProbeRuntime;
import me.towdium.jecharacters.probe.runtime.ProbeRuntimeEngine;
import dev.vfyjxf.phonin.AbbrevPolicy;
import dev.vfyjxf.phonin.Keyboard;
import dev.vfyjxf.phonin.PhonInConfig;
import dev.vfyjxf.phonin.PhonInEngine;
import dev.vfyjxf.phonin.PhoneticSpec;
import dev.vfyjxf.phonin.fuzzy.FuzzyRules;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class CompatProbeEndToEndTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void tearDown() {
        ProbeTransformLog.reset();
        ProbeRuntime.resetForTests(null);
    }

    @Test
    void fullPipelineScanTransformExecuteExportAndSettle() throws Exception {
        // 1. Build a synthetic target mod jar with search UI methods, an advisory method, and a packet noise class
        Map<String, byte[]> modClasses = new HashMap<>();
        String screenInternal = "com/demo/storage/client/StorageSearchScreen";
        String packetInternal = "com/demo/storage/network/SyncPacket";
        modClasses.put(screenInternal, buildSearchScreenClass(screenInternal));
        modClasses.put(packetInternal, buildNoisePacketClass(packetInternal));

        Path modJar = tempDir.resolve("demostorage-1.2.3-1.21.1.jar");
        writeModJar(modJar, modClasses);

        // 2. Prepare a generate.yaml with one broken existing target belonging to this mod
        Path generateYaml = tempDir.resolve("generate.yaml");
        Files.writeString(generateYaml, """
                "suffix": [
                  "dev.emi.emi.search.EmiSearch:bake()V", # EMI
                ]
                "contains": [
                  "com.demo.storage.client.StorageSearchScreen:oldRemovedMethod(Ljava/lang/String;)Z", # Demo Storage (old)
                ]
                "equals": [
                ]
                "regExp": [
                ]
                "startsWith": [
                ]
                """, StandardCharsets.UTF_8);

        // 3. Run static scan
        ModJarScanner.ScanOptions scanOpts = new ModJarScanner.ScanOptions();
        scanOpts.jars = List.of(modJar);
        scanOpts.loader = "neoforge";
        scanOpts.mcVersion = "1.21.1";
        scanOpts.probeId = "issue-42-demostorage";
        scanOpts.generateYamlPath = generateYaml;

        ModJarScanner scanner = new ModJarScanner();
        ModJarScanner.ScanResult scanResult = scanner.scan(scanOpts);
        ProbeManifest manifest = scanResult.manifest;

        assertEquals("Demo Storage", manifest.targetMod.name);
        assertEquals("1.2.3", manifest.targetMod.version);
        assertTrue(manifest.targetMod.modIds.contains("demostorage"));

        // Broken existing target must be flagged as MISSING_IN_JAR
        assertTrue(manifest.existingTargets.stream()
                .anyMatch(e -> e.target.contains("oldRemovedMethod") && "MISSING_IN_JAR".equals(e.status)),
                "Expected oldRemovedMethod to be flagged MISSING_IN_JAR");

        // Advisory unsupported String.indexOf must be recorded
        assertTrue(manifest.advisories.stream()
                .anyMatch(a -> a.target.contains("legacyIndexOf") && a.pattern.contains("String.indexOf")),
                "Expected legacyIndexOf advisory");

        // Verify search candidates were found with proper modes
        ProbeCandidate containsCand = findCandidate(manifest, "contains", "matchesItem");
        ProbeCandidate regexCand = findCandidate(manifest, "regExp", "matchesRegex");
        ProbeCandidate startsWithCand = findCandidate(manifest, "startsWith", "startsWithFilter");
        ProbeCandidate equalsCand = findCandidate(manifest, "equals", "strictEqualsSearch");
        assertEquals("active", containsCand.mode);
        assertEquals("active", regexCand.mode);
        assertEquals("active", startsWithCand.mode);
        assertEquals("observe", equalsCand.mode, "equals candidates must default to observe mode for safety");

        // 4. Instrument classes via ProbeClassTransformer and wire real PhonIn runtime
        ProbeClassTransformer transformer = new ProbeClassTransformer(manifest);
        ProbeRuntimeEngine engine = ProbeRuntime.init(manifest);
        engine.setPinyinMatcher(new RealPhonInMatcher());
        engine.setScreenNameSupplier(() -> "com.demo.storage.client.StorageSearchScreen");
        engine.setLanguageCodeSupplier(() -> "zh_cn");
        engine.setJechVersion("4.5.30");

        TransformingClassLoader loader = new TransformingClassLoader(modClasses, transformer);
        Class<?> screenCls = loader.loadClass("com.demo.storage.client.StorageSearchScreen");
        Class<?> packetCls = loader.loadClass("com.demo.storage.network.SyncPacket");

        Method matchesItem = screenCls.getMethod("matchesItem", String.class, String.class);
        Method matchesRegex = screenCls.getMethod("matchesRegex", String.class, Pattern.class);
        Method startsWithFilter = screenCls.getMethod("startsWithFilter", String.class, String.class);
        Method strictEqualsSearch = screenCls.getMethod("strictEqualsSearch", String.class, String.class);
        Method handlePacket = packetCls.getMethod("handle", String.class);

        // ASCII traffic should be completely transparent and create zero pinyin deltas
        assertTrue((Boolean) matchesItem.invoke(null, "minecraft:iron_ingot", "iron"));
        assertTrue((Boolean) handlePacket.invoke(null, "minecraft:air"));
        assertEquals(0, engine.getTotalPinyinDeltaHits());

        // Start a focused recording session and perform pinyin searches on Chinese item names
        engine.startSession("storage-search");
        assertTrue((Boolean) matchesItem.invoke(null, "铁锭", "tie"), "Active contains probe should match pinyin");
        assertTrue((Boolean) matchesItem.invoke(null, "钻石剑", "zsj"), "Active contains probe should match initials");
        assertTrue((Boolean) matchesRegex.invoke(null, "钻石剑", Pattern.compile(".*zuan.*")), "Active regExp probe should match pinyin");
        assertTrue((Boolean) startsWithFilter.invoke(null, "红石粉", "hs"), "Active startsWith probe should match pinyin prefix");

        // Observe-only equals candidate returns vanilla false, YET still records the pinyinDelta hit!
        assertFalse((Boolean) strictEqualsSearch.invoke(null, "铁锭", "tieding"), "Observe equals probe must preserve vanilla return");
        engine.stopSession();
        engine.setUserConfirmation(true, "输入 tie 和 zsj 均能搜到对应物品");

        assertTrue(engine.getTotalPinyinDeltaCandidates() >= 4);

        // 5. Export report + Markdown summary
        Path exportDir = tempDir.resolve("jech-probe");
        ProbeRuntimeEngine.ExportedFiles exported = engine.exportToDirectory(exportDir);
        assertTrue(Files.isRegularFile(exported.jsonFile()));
        assertTrue(Files.isRegularFile(exported.markdownFile()));

        String mdContent = Files.readString(exported.markdownFile(), StandardCharsets.UTF_8);
        assertTrue(mdContent.contains("JECH_PROBE_REPORT_START"));
        assertTrue(mdContent.contains("StorageSearchScreen:matchesItem"));

        // 6. Settle directly from the Markdown summary (simulating user pasting it in a GitHub Issue comment!)
        ProbeSettler settler = new ProbeSettler();
        ProbeSettler.SettleOptions settleOpts = new ProbeSettler.SettleOptions();
        settleOpts.reportPath = exported.markdownFile();
        settleOpts.generateYamlPath = generateYaml;
        settleOpts.applyChanges = true;

        ProbeSettler.SettlementResult settled = settler.settle(settleOpts);
        assertEquals(3, settled.approved.size(), "contains, regExp, startsWith should be auto-approved");
        assertEquals(1, settled.needsReview.size(), "equals should be placed into needsReview");
        assertEquals("equals", settled.needsReview.get(0).type);
        assertEquals(3, settled.appliedToYaml.size());
        assertEquals(1, settled.brokenExisting.size());

        // Verify generate.yaml was cleanly patched and remains valid YAML
        Map<String, List<String>> updatedYaml = GenerateYamlHelper.readGenerateYaml(generateYaml);
        assertTrue(updatedYaml.get("contains").stream().anyMatch(s -> s.contains("matchesItem")));
        assertTrue(updatedYaml.get("regExp").stream().anyMatch(s -> s.contains("matchesRegex")));
        assertTrue(updatedYaml.get("startsWith").stream().anyMatch(s -> s.contains("startsWithFilter")));
        assertTrue(updatedYaml.get("equals").isEmpty(), "equals must not be auto-applied without review");

        // Re-running settlement must be idempotent
        ProbeSettler.SettlementResult rerun = settler.settle(settleOpts);
        assertEquals(0, rerun.appliedToYaml.size());
        assertEquals(3, rerun.alreadyPresent.size());
    }

    private static ProbeCandidate findCandidate(ProbeManifest manifest, String type, String methodName) {
        return manifest.candidates.stream()
                .filter(c -> type.equals(c.type) && methodName.equals(c.methodName))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing candidate " + type + ":" + methodName));
    }

    private static byte[] buildSearchScreenClass(String internalName) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);

        // public static boolean matchesItem(String name, String query) { return name.toLowerCase().contains(query.toLowerCase()); }
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                "matchesItem", "(Ljava/lang/String;Ljava/lang/String;)Z", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/String", "toLowerCase", "()Ljava/lang/String;", false);
        mv.visitVarInsn(Opcodes.ALOAD, 1);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/String", "toLowerCase", "()Ljava/lang/String;", false);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/String", "contains", "(Ljava/lang/CharSequence;)Z", false);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        // public static boolean matchesRegex(String name, Pattern p) { return p.matcher(name).find(); }
        mv = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                "matchesRegex", "(Ljava/lang/String;Ljava/util/regex/Pattern;)Z", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 1);
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/util/regex/Pattern", "matcher", "(Ljava/lang/CharSequence;)Ljava/util/regex/Matcher;", false);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/util/regex/Matcher", "find", "()Z", false);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        // public static boolean startsWithFilter(String name, String prefix) { return name.toLowerCase().startsWith(prefix.toLowerCase()); }
        mv = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                "startsWithFilter", "(Ljava/lang/String;Ljava/lang/String;)Z", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/String", "toLowerCase", "()Ljava/lang/String;", false);
        mv.visitVarInsn(Opcodes.ALOAD, 1);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/String", "toLowerCase", "()Ljava/lang/String;", false);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/String", "startsWith", "(Ljava/lang/String;)Z", false);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        // public static boolean strictEqualsSearch(String name, String query) { return name.toLowerCase().equals(query.toLowerCase()); }
        mv = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                "strictEqualsSearch", "(Ljava/lang/String;Ljava/lang/String;)Z", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/String", "toLowerCase", "()Ljava/lang/String;", false);
        mv.visitVarInsn(Opcodes.ALOAD, 1);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/String", "toLowerCase", "()Ljava/lang/String;", false);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/String", "equals", "(Ljava/lang/Object;)Z", false);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        // public static boolean legacyIndexOf(String name, String query) { return name.toLowerCase().indexOf(query) >= 0; }
        mv = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                "legacyIndexOf", "(Ljava/lang/String;Ljava/lang/String;)Z", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/String", "toLowerCase", "()Ljava/lang/String;", false);
        mv.visitVarInsn(Opcodes.ALOAD, 1);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/String", "indexOf", "(Ljava/lang/String;)I", false);
        Label neg = new Label();
        Label end = new Label();
        mv.visitJumpInsn(Opcodes.IFLT, neg);
        mv.visitInsn(Opcodes.ICONST_1);
        mv.visitJumpInsn(Opcodes.GOTO, end);
        mv.visitLabel(neg);
        mv.visitInsn(Opcodes.ICONST_0);
        mv.visitLabel(end);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildNoisePacketClass(String internalName) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);

        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                "handle", "(Ljava/lang/String;)Z", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitLdcInsn("minecraft:");
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/String", "contains", "(Ljava/lang/CharSequence;)Z", false);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        cw.visitEnd();
        return cw.toByteArray();
    }

    private static void writeModJar(Path jarPath, Map<String, byte[]> classes) throws IOException {
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(jarPath))) {
            zos.putNextEntry(new ZipEntry("META-INF/neoforge.mods.toml"));
            zos.write("""
                    modLoader = "javafml"
                    [[mods]]
                    modId = "demostorage"
                    version = "1.2.3"
                    displayName = "Demo Storage"
                    """.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();

            for (Map.Entry<String, byte[]> e : classes.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey() + ".class"));
                zos.write(e.getValue());
                zos.closeEntry();
            }
        }
    }

    private static final class TransformingClassLoader extends ClassLoader {
        private final Map<String, byte[]> rawClasses;
        private final ProbeClassTransformer transformer;

        TransformingClassLoader(Map<String, byte[]> rawClasses, ProbeClassTransformer transformer) {
            super(CompatProbeEndToEndTest.class.getClassLoader());
            this.rawClasses = rawClasses;
            this.transformer = transformer;
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            String internal = name.replace('.', '/');
            byte[] bytes = rawClasses.get(internal);
            if (bytes == null) throw new ClassNotFoundException(name);
            if (transformer.accept(internal)) {
                ClassNode cn = new ClassNode();
                new ClassReader(bytes).accept(cn, 0);
                transformer.transform(cn);
                ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
                cn.accept(cw);
                bytes = cw.toByteArray();
            }
            return defineClass(name, bytes, 0, bytes.length);
        }
    }

    private static final class RealPhonInMatcher implements PinyinMatcher {
        private final PhonInEngine phonIn = PhonInEngine.builder(
                PhonInConfig.builder(PhoneticSpec.MANDARIN)
                        .keyboard(Keyboard.IDENTITY)
                        .abbrevPolicy(AbbrevPolicy.INITIALS)
                        .fuzzy(FuzzyRules.ZH_Z, true)
                        .fuzzy(FuzzyRules.SH_S, true)
                        .fuzzy(FuzzyRules.CH_C, true)
                        .build())
                .dictionaries(b -> b.loadClasspath(PhoneticSpec.MANDARIN))
                .build();
        private final Pattern hitPattern = Pattern.compile("a");

        @Override
        public boolean isAvailable() {
            return true;
        }

        @Override
        public boolean contains(String haystack, CharSequence query) {
            return phonIn.contains(haystack, query.toString());
        }

        @Override
        public boolean startsWith(String haystack, String prefix) {
            return phonIn.begins(haystack, prefix);
        }

        @Override
        public boolean startsWith(String haystack, String prefix, int offset) {
            return offset >= 0 && offset <= haystack.length() && phonIn.begins(haystack.substring(offset), prefix);
        }

        @Override
        public boolean matches(String haystack, String regex) {
            String s2 = regex;
            boolean start = s2.startsWith(".*");
            boolean end = s2.endsWith(".*");
            if (start && end && s2.length() < 4) end = false;
            if (start || end) s2 = s2.substring(start ? 2 : 0, s2.length() - (end ? 2 : 0));
            return phonIn.contains(haystack, s2);
        }

        @Override
        public Matcher matcher(Pattern pattern, CharSequence haystack) {
            boolean result = ((pattern.flags() & Pattern.CASE_INSENSITIVE) != 0)
                    ? matches(haystack.toString().toLowerCase(Locale.ROOT), pattern.pattern().toLowerCase(Locale.ROOT))
                    : matches(haystack.toString(), pattern.pattern());
            return result ? hitPattern.matcher("a") : hitPattern.matcher("");
        }

        @Override
        public boolean equalsMatch(String haystack, Object other) {
            return other instanceof String s && phonIn.matches(haystack, s);
        }
    }
}
