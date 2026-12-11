package me.towdium.jecharacters.utils;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ProfilerLuceneTest {

    private static final Path GUIDEME_JAR =
            Path.of(
                    "/Users/vfyjxf/.gradle/caches/modules-2/files-2.1/org.appliedenergistics/guideme/21.1.1/"
                            + "175e3cd25b088777e942e860b333b10605fbc199/guideme-21.1.1.jar");
    private static final Path ARS_NOUVEAU_JAR =
            Path.of("/Users/vfyjxf/ModdingGround/Data/jech-compat/cache/mods/ars_nouveau-1.21.1-5.13.3.jar");

    @Test
    void scansRealGuideMeJarAndOutputsCopyableLocators() throws Exception {
        assumeTrue(Files.isRegularFile(GUIDEME_JAR), "guideme-21.1.1.jar not present");

        List<Profiler.LuceneEntry> entries;
        try (ZipFile zip = new ZipFile(GUIDEME_JAR.toFile())) {
            entries = Profiler.scanLuceneInJar(zip);
        }

        assertEquals(1, entries.size());
        Profiler.LuceneEntry entry = entries.get(0);
        assertEquals("guideme.internal.shaded.lucene", entry.lucenePackage);
        assertTrue(entry.shadowed);

        assertTrue(
                entry.analyzers.stream()
                        .anyMatch(
                                a ->
                                        "wrapReturn".equals(a.mode)
                                                && ("guideme.internal.search.LanguageSpecificAnalyzerWrapper:getWrappedAnalyzer"
                                                                + "(Ljava/lang/String;)Lguideme/internal/shaded/lucene/analysis/Analyzer;")
                                                        .equals(a.target)),
                "Expected GuideME analyzer locator in " + entry.analyzers);
        assertTrue(
                entry.queries.stream()
                        .anyMatch(
                                q ->
                                        "wrapReturn".equals(q.mode)
                                                && ("guideme.internal.search.GuideQueryParser:parse"
                                                                + "(Ljava/lang/String;Lguideme/internal/shaded/lucene/analysis/Analyzer;"
                                                                + "Ljava/util/Collection;)Lguideme/internal/shaded/lucene/search/Query;")
                                                        .equals(q.target)),
                "Expected GuideME query locator in " + entry.queries);
    }

    @Test
    void scansRealArsNouveauJarAndOutputsCopyableLocators() throws Exception {
        assumeTrue(Files.isRegularFile(ARS_NOUVEAU_JAR), "ars_nouveau-1.21.1-5.13.3.jar not present");

        List<Profiler.LuceneEntry> entries;
        try (ZipFile zip = new ZipFile(ARS_NOUVEAU_JAR.toFile())) {
            entries = Profiler.scanLuceneInJar(zip);
        }

        assertEquals(1, entries.size());
        Profiler.LuceneEntry entry = entries.get(0);
        assertEquals("org.apache.lucene.ars_nouveau", entry.lucenePackage);
        assertTrue(entry.shadowed);

        assertTrue(
                entry.analyzers.stream()
                        .anyMatch(
                                a ->
                                        "setStaticField".equals(a.mode)
                                                && "com.hollingsworth.arsnouveau.api.documentation.search.Search:initSearchIndex()V"
                                                        .equals(a.target)
                                                && "com.hollingsworth.arsnouveau.api.documentation.search.Search"
                                                        .equals(a.fieldOwner)
                                                && "cjkAnalyzer".equals(a.fieldName)
                                                && "Lorg/apache/lucene/ars_nouveau/analysis/Analyzer;"
                                                        .equals(a.fieldDesc)),
                "Expected Ars Nouveau static field analyzer locator");

        assertTrue(
                entry.queries.stream()
                        .anyMatch(
                                q ->
                                        "wrapCall".equals(q.mode)
                                                && "com.hollingsworth.arsnouveau.api.documentation.search.Search:search(Ljava/lang/String;)Ljava/util/List;"
                                                        .equals(q.target)
                                                && "org.apache.lucene.ars_nouveau.queryparser.classic.MultiFieldQueryParser"
                                                        .equals(q.callOwner)
                                                && "parse".equals(q.callName)
                                                && "(Ljava/lang/String;)Lorg/apache/lucene/ars_nouveau/search/Query;"
                                                        .equals(q.callDesc)),
                "Expected Ars Nouveau wrapCall query locator");
    }

    @Test
    void scansNonShadowedStandardLuceneClass() {
        ClassNode node = new ClassNode();
        node.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "example/unshaded/SearchEngine", null, "java/lang/Object", null);

        MethodVisitor mv1 =
                node.visitMethod(
                        Opcodes.ACC_PUBLIC,
                        "getAnalyzer",
                        "(Ljava/lang/String;)Lorg/apache/lucene/analysis/Analyzer;",
                        null,
                        null);
        mv1.visitCode();
        mv1.visitInsn(Opcodes.ACONST_NULL);
        mv1.visitInsn(Opcodes.ARETURN);
        mv1.visitMaxs(1, 2);
        mv1.visitEnd();

        MethodVisitor mv2 =
                node.visitMethod(
                        Opcodes.ACC_PUBLIC,
                        "runSearch",
                        "(Lorg/apache/lucene/queryparser/classic/QueryParser;Ljava/lang/String;)V",
                        null,
                        null);
        mv2.visitCode();
        mv2.visitVarInsn(Opcodes.ALOAD, 1);
        mv2.visitVarInsn(Opcodes.ALOAD, 2);
        mv2.visitMethodInsn(
                Opcodes.INVOKEVIRTUAL,
                "org/apache/lucene/queryparser/classic/QueryParser",
                "parse",
                "(Ljava/lang/String;)Lorg/apache/lucene/search/Query;",
                false);
        mv2.visitInsn(Opcodes.POP);
        mv2.visitInsn(Opcodes.RETURN);
        mv2.visitMaxs(2, 3);
        mv2.visitEnd();

        List<Profiler.LuceneEntry> entries = Profiler.scanLuceneInClass(node);
        assertEquals(1, entries.size());
        Profiler.LuceneEntry entry = entries.get(0);
        assertEquals("org.apache.lucene", entry.lucenePackage);
        assertFalse(entry.shadowed);
        assertEquals(1, entry.analyzers.size());
        assertEquals("wrapReturn", entry.analyzers.get(0).mode);
        assertEquals(
                "example.unshaded.SearchEngine:getAnalyzer(Ljava/lang/String;)Lorg/apache/lucene/analysis/Analyzer;",
                entry.analyzers.get(0).target);
        assertEquals(1, entry.queries.size());
        assertEquals("wrapCall", entry.queries.get(0).mode);
        assertEquals(
                "example.unshaded.SearchEngine:runSearch(Lorg/apache/lucene/queryparser/classic/QueryParser;Ljava/lang/String;)V",
                entry.queries.get(0).target);
        assertEquals("org.apache.lucene.queryparser.classic.QueryParser", entry.queries.get(0).callOwner);
        assertEquals("parse", entry.queries.get(0).callName);
        assertEquals("(Ljava/lang/String;)Lorg/apache/lucene/search/Query;", entry.queries.get(0).callDesc);
    }
}
