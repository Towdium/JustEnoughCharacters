package me.towdium.jecharacters.utils.shadow;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.towdium.jecharacters.asm.transformers.ShadowLuceneTransformer;
import me.towdium.jecharacters.config.JechConfig;
import me.towdium.jecharacters.utils.Match;
import me.towdium.jecharacters.utils.ShadowLuceneHooks;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.LdcInsnNode;

import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ShadowClassGeneratorTest {

    private static final Path GUIDEME_JAR =
            Path.of(
                    "/Users/vfyjxf/.gradle/caches/modules-2/files-2.1/org.appliedenergistics/guideme/21.1.1/"
                            + "175e3cd25b088777e942e860b333b10605fbc199/guideme-21.1.1.jar");
    private static final Path ARS_NOUVEAU_JAR =
            Path.of("/Users/vfyjxf/ModdingGround/Data/jech-compat/cache/mods/ars_nouveau-1.21.1-5.13.3.jar");

    private static final String SHADOW_LUCENE_CONFIG_JSON =
            """
            {
              "lucene": {
                "default": [
                  {
                    "id": "guideme",
                    "lucenePackage": "guideme.internal.shaded.lucene",
                    "analyzers": [
                      {
                        "mode": "wrapReturn",
                        "target": "guideme.internal.search.LanguageSpecificAnalyzerWrapper:getWrappedAnalyzer(Ljava/lang/String;)Lguideme/internal/shaded/lucene/analysis/Analyzer;",
                        "fieldArgIndex": 1,
                        "fieldSuffixes": ["_cn", "_zh"]
                      }
                    ],
                    "queries": [
                      {
                        "mode": "wrapReturn",
                        "target": "guideme.internal.search.GuideQueryParser:parse(Ljava/lang/String;Lguideme/internal/shaded/lucene/analysis/Analyzer;Ljava/util/Collection;)Lguideme/internal/shaded/lucene/search/Query;",
                        "queryArgIndex": 0,
                        "analyzerArgIndex": 1,
                        "languagesArgIndex": 2,
                        "fields": [
                          {"name": "page_title_{lang}", "boost": 1.2},
                          {"name": "page_text_{lang}", "boost": 1.0}
                        ],
                        "allowPrefix": true
                      }
                    ]
                  },
                  {
                    "id": "ars_nouveau",
                    "lucenePackage": "org.apache.lucene.ars_nouveau",
                    "analyzers": [
                      {
                        "mode": "setStaticField",
                        "target": "com.hollingsworth.arsnouveau.api.documentation.search.Search:initSearchIndex()V",
                        "fieldOwner": "com.hollingsworth.arsnouveau.api.documentation.search.Search",
                        "fieldName": "cjkAnalyzer",
                        "fieldDesc": "Lorg/apache/lucene/ars_nouveau/analysis/Analyzer;"
                      }
                    ],
                    "queries": [
                      {
                        "mode": "wrapCall",
                        "target": "com.hollingsworth.arsnouveau.api.documentation.search.Search:search(Ljava/lang/String;)Ljava/util/List;",
                        "callOwner": "org.apache.lucene.ars_nouveau.queryparser.classic.MultiFieldQueryParser",
                        "callName": "parse",
                        "callDesc": "(Ljava/lang/String;)Lorg/apache/lucene/ars_nouveau/search/Query;",
                        "queryArgIndex": 0,
                        "fields": [
                          {"name": "titleCjk", "boost": 4.0},
                          {"name": "tagsCjk", "boost": 2.0}
                        ],
                        "allowPrefix": true
                      }
                    ]
                  }
                ],
                "additional": []
              }
            }
            """;

    @BeforeEach
    void resetConfig() {
        JechConfig.enumKeyboard = JechConfig.Spell.QUANPIN;
        JechConfig.enableFZh2z = true;
        JechConfig.enableFSh2s = true;
        JechConfig.enableFCh2c = true;
        JechConfig.enableFAng2an = true;
        JechConfig.enableFIng2in = true;
        JechConfig.enableFEng2en = true;
        JechConfig.enableFU2v = true;
        Match.onConfigChange();
    }

    @AfterEach
    void restoreConfig() {
        resetConfig();
    }

    private static ShadowLuceneTransformer newConfiguredTransformer() {
        ShadowLuceneTransformer transformer = new ShadowLuceneTransformer();
        JsonObject config = JsonParser.parseString(SHADOW_LUCENE_CONFIG_JSON).getAsJsonObject();
        transformer.init(config, Set.of());
        return transformer;
    }

    @Test
    void generateClassEmitsAndRemapsDynamicBridgeSubclass() throws Exception {
        String targetClass = "me.towdium.jecharacters.generated.test.PinyinPredicateBridge";
        String targetInternal = targetClass.replace('.', '/');

        ShadowClassGenerator.GeneratedBundle bundle =
                ShadowClassGenerator.builder(ShadowClassGeneratorTest.class.getClassLoader())
                        .remapPackage("fake.upstream.util", "java.util.function")
                        .generateClass(
                                targetClass,
                                ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS,
                                cv -> {
                                    cv.visit(
                                            Opcodes.V17,
                                            Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL,
                                            targetInternal,
                                            null,
                                            "java/lang/Object",
                                            new String[] {"fake/upstream/util/BiPredicate"});

                                    MethodVisitor init =
                                            cv.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
                                    init.visitCode();
                                    init.visitVarInsn(Opcodes.ALOAD, 0);
                                    init.visitMethodInsn(
                                            Opcodes.INVOKESPECIAL,
                                            "java/lang/Object",
                                            "<init>",
                                            "()V",
                                            false);
                                    init.visitInsn(Opcodes.RETURN);
                                    init.visitMaxs(0, 0);
                                    init.visitEnd();

                                    MethodVisitor test =
                                            cv.visitMethod(
                                                    Opcodes.ACC_PUBLIC,
                                                    "test",
                                                    "(Ljava/lang/Object;Ljava/lang/Object;)Z",
                                                    null,
                                                    null);
                                    test.visitCode();
                                    test.visitVarInsn(Opcodes.ALOAD, 1);
                                    test.visitTypeInsn(Opcodes.CHECKCAST, "java/lang/String");
                                    test.visitVarInsn(Opcodes.ALOAD, 2);
                                    test.visitTypeInsn(Opcodes.CHECKCAST, "java/lang/CharSequence");
                                    test.visitMethodInsn(
                                            Opcodes.INVOKESTATIC,
                                            "me/towdium/jecharacters/utils/Match",
                                            "contains",
                                            "(Ljava/lang/String;Ljava/lang/CharSequence;)Z",
                                            false);
                                    test.visitInsn(Opcodes.IRETURN);
                                    test.visitMaxs(0, 0);
                                    test.visitEnd();

                                    cv.visitEnd();
                                })
                        .build();

        Class<?> generated = bundle.loadClass(targetClass);
        @SuppressWarnings("unchecked")
        BiPredicate<String, String> predicate =
                (BiPredicate<String, String>) generated.getDeclaredConstructor().newInstance();

        assertTrue(predicate.test("赛特斯石英晶体", "stssy"));
        assertTrue(predicate.test("分子装配室", "zuanpei"));
        assertFalse(predicate.test("分子装配室", "tieding"));
    }

    @Test
    void shadowLuceneSupportWorksAgainstRealGuideMe2111Jar() throws Exception {
        assumeTrue(Files.isRegularFile(GUIDEME_JAR), "Real guideme-21.1.1.jar not present in local cache");

        try (URLClassLoader guideMeLoader =
                new URLClassLoader(new URL[] {GUIDEME_JAR.toUri().toURL()}, ClassLoader.getPlatformClassLoader())) {
            ShadowLuceneSupport support = ShadowLuceneSupport.forGuideMe(guideMeLoader);
            ShadowLuceneSupport cached = ShadowLuceneSupport.forGuideMe(guideMeLoader);
            assertSame(support, cached, "ShadowLuceneSupport should cache per (package, ClassLoader)");

            Object analyzer = support.newAnalyzer();
            Class<?> luceneAnalyzer =
                    guideMeLoader.loadClass("guideme.internal.shaded.lucene.analysis.Analyzer");
            assertTrue(luceneAnalyzer.isInstance(analyzer));

            Class<?> dirClass =
                    guideMeLoader.loadClass("guideme.internal.shaded.lucene.store.ByteBuffersDirectory");
            Class<?> baseDirClass =
                    guideMeLoader.loadClass("guideme.internal.shaded.lucene.store.Directory");
            Class<?> iwcClass =
                    guideMeLoader.loadClass("guideme.internal.shaded.lucene.index.IndexWriterConfig");
            Class<?> iwClass =
                    guideMeLoader.loadClass("guideme.internal.shaded.lucene.index.IndexWriter");
            Class<?> docClass =
                    guideMeLoader.loadClass("guideme.internal.shaded.lucene.document.Document");
            Class<?> textFieldClass =
                    guideMeLoader.loadClass("guideme.internal.shaded.lucene.document.TextField");
            Class<?> fieldStoreClass =
                    guideMeLoader.loadClass("guideme.internal.shaded.lucene.document.Field$Store");
            Class<?> indexableFieldClass =
                    guideMeLoader.loadClass("guideme.internal.shaded.lucene.index.IndexableField");

            Object dir = dirClass.getDeclaredConstructor().newInstance();
            Object iwc = iwcClass.getConstructor(luceneAnalyzer).newInstance(analyzer);
            Object writer = iwClass.getConstructor(baseDirClass, iwcClass).newInstance(dir, iwc);
            Object storeYes = Enum.valueOf(fieldStoreClass.asSubclass(Enum.class), "YES");

            Constructor<?> textFieldCtor =
                    textFieldClass.getConstructor(String.class, String.class, fieldStoreClass);
            Method addField = docClass.getMethod("add", indexableFieldClass);
            Method addDoc = iwClass.getMethod("addDocument", Iterable.class);

            String titleField = "page_title_zh";
            String[][] docs = {
                {"certus", "赛特斯石英晶体"},
                {"drive", "ME驱动器"},
                {"assembler", "分子装配室"}
            };
            for (String[] entry : docs) {
                Object doc = docClass.getDeclaredConstructor().newInstance();
                addField.invoke(doc, textFieldCtor.newInstance("id", entry[0], storeYes));
                addField.invoke(doc, textFieldCtor.newInstance(titleField, entry[1], storeYes));
                addDoc.invoke(writer, doc);
            }
            iwClass.getMethod("close").invoke(writer);

            Class<?> dirReaderClass =
                    guideMeLoader.loadClass("guideme.internal.shaded.lucene.index.DirectoryReader");
            Class<?> indexReaderClass =
                    guideMeLoader.loadClass("guideme.internal.shaded.lucene.index.IndexReader");
            Class<?> searcherClass =
                    guideMeLoader.loadClass("guideme.internal.shaded.lucene.search.IndexSearcher");
            Class<?> queryClass =
                    guideMeLoader.loadClass("guideme.internal.shaded.lucene.search.Query");
            Class<?> queryParserClass =
                    guideMeLoader.loadClass("guideme.internal.search.GuideQueryParser");

            Object reader = dirReaderClass.getMethod("open", baseDirClass).invoke(null, dir);
            Object searcher = searcherClass.getConstructor(indexReaderClass).newInstance(reader);
            Method searchMethod = searcherClass.getMethod("search", queryClass, int.class);
            Method parseMethod =
                    queryParserClass.getMethod(
                            "parse", String.class, luceneAnalyzer, Collection.class);

            Object q1 = parseMethod.invoke(null, "stssy", analyzer, List.of("zh"));
            assertEquals(1, totalHits(searchMethod.invoke(searcher, q1, 10)), "q1=" + q1);
            Object q1Exact = parseMethod.invoke(null, "stssyjt", analyzer, List.of("zh"));
            assertEquals(1, totalHits(searchMethod.invoke(searcher, q1Exact, 10)), "q1Exact=" + q1Exact);

            Object q2 = support.buildQuery(true, titleField, "zhuangpeisi");
            assertEquals(1, totalHits(searchMethod.invoke(searcher, q2, 10)), "q2=" + q2);

            Object q3 = support.buildQuery(true, titleField, "saitesi");
            assertEquals(1, totalHits(searchMethod.invoke(searcher, q3, 10)), "q3=" + q3);

            indexReaderClass.getMethod("close").invoke(reader);

            JechConfig.enumKeyboard = JechConfig.Spell.XIAOHE;
            Match.onConfigChange();
            Object dirXiaohe = dirClass.getDeclaredConstructor().newInstance();
            Object iwcXiaohe = iwcClass.getConstructor(luceneAnalyzer).newInstance(analyzer);
            Object writerXiaohe = iwClass.getConstructor(baseDirClass, iwcClass).newInstance(dirXiaohe, iwcXiaohe);
            Object docDrive = docClass.getDeclaredConstructor().newInstance();
            addField.invoke(docDrive, textFieldCtor.newInstance("id", "drive", storeYes));
            addField.invoke(docDrive, textFieldCtor.newInstance(titleField, "红石驱动器", storeYes));
            addDoc.invoke(writerXiaohe, docDrive);
            iwClass.getMethod("close").invoke(writerXiaohe);

            Object readerXiaohe = dirReaderClass.getMethod("open", baseDirClass).invoke(null, dirXiaohe);
            Object searcherXiaohe = searcherClass.getConstructor(indexReaderClass).newInstance(readerXiaohe);
            Object q4 = parseMethod.invoke(null, "hsui", analyzer, List.of("zh"));
            assertEquals(1, totalHits(searchMethod.invoke(searcherXiaohe, q4, 10)), "q4=" + q4);
            indexReaderClass.getMethod("close").invoke(readerXiaohe);
        }
    }

    @Test
    void guideMeTransformerEndToEndSupportsPinyinFuzzyAndHighlighter() throws Exception {
        assumeTrue(Files.isRegularFile(GUIDEME_JAR), "Real guideme-21.1.1.jar not present in local cache");

        ShadowLuceneTransformer transformer = newConfiguredTransformer();
        ClassLoader testLoader = ShadowClassGeneratorTest.class.getClassLoader();

        try (URLClassLoader rawGuideMeLoader =
                new URLClassLoader(new URL[] {GUIDEME_JAR.toUri().toURL()}, ClassLoader.getPlatformClassLoader())) {
            Map<String, byte[]> transformedBytes = new HashMap<>();
            for (String internalName : transformer.targetClasses()) {
                if (!internalName.startsWith("guideme/")) continue;
                String resource = internalName + ".class";
                try (InputStream in = rawGuideMeLoader.getResourceAsStream(resource)) {
                    ClassReader reader = new ClassReader(in.readAllBytes());
                    ClassNode node = new ClassNode();
                    reader.accept(node, 0);
                    assertTrue(transformer.accept(node.name));
                    transformer.transform(node);
                    ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
                    node.accept(writer);
                    transformedBytes.put(internalName.replace('/', '.'), writer.toByteArray());
                }
            }

            URLClassLoader transformedGuideMeLoader =
                    new URLClassLoader(new URL[] {GUIDEME_JAR.toUri().toURL()}, ClassLoader.getPlatformClassLoader()) {
                        @Override
                        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                            synchronized (getClassLoadingLock(name)) {
                                Class<?> loaded = findLoadedClass(name);
                                if (loaded != null) {
                                    return loaded;
                                }
                                if (name.startsWith("me.towdium.jecharacters.") || name.startsWith("dev.vfyjxf.phonin.")) {
                                    return testLoader.loadClass(name);
                                }
                                byte[] bytes = transformedBytes.get(name);
                                if (bytes != null) {
                                    Class<?> c = defineClass(name, bytes, 0, bytes.length);
                                    if (resolve) {
                                        resolveClass(c);
                                    }
                                    return c;
                                }
                                return super.loadClass(name, resolve);
                            }
                        }
                    };
            try (transformedGuideMeLoader) {
                Class<?> wrapperClass =
                        transformedGuideMeLoader.loadClass("guideme.internal.search.LanguageSpecificAnalyzerWrapper");
                Class<?> queryParserClass =
                        transformedGuideMeLoader.loadClass("guideme.internal.search.GuideQueryParser");
                Class<?> luceneAnalyzer =
                        transformedGuideMeLoader.loadClass("guideme.internal.shaded.lucene.analysis.Analyzer");
                Class<?> dirClass =
                        transformedGuideMeLoader.loadClass("guideme.internal.shaded.lucene.store.ByteBuffersDirectory");
                Class<?> baseDirClass =
                        transformedGuideMeLoader.loadClass("guideme.internal.shaded.lucene.store.Directory");
                Class<?> iwcClass =
                        transformedGuideMeLoader.loadClass("guideme.internal.shaded.lucene.index.IndexWriterConfig");
                Class<?> iwClass =
                        transformedGuideMeLoader.loadClass("guideme.internal.shaded.lucene.index.IndexWriter");
                Class<?> docClass =
                        transformedGuideMeLoader.loadClass("guideme.internal.shaded.lucene.document.Document");
                Class<?> textFieldClass =
                        transformedGuideMeLoader.loadClass("guideme.internal.shaded.lucene.document.TextField");
                Class<?> fieldStoreClass =
                        transformedGuideMeLoader.loadClass("guideme.internal.shaded.lucene.document.Field$Store");
                Class<?> indexableFieldClass =
                        transformedGuideMeLoader.loadClass("guideme.internal.shaded.lucene.index.IndexableField");
                Class<?> dirReaderClass =
                        transformedGuideMeLoader.loadClass("guideme.internal.shaded.lucene.index.DirectoryReader");
                Class<?> indexReaderClass =
                        transformedGuideMeLoader.loadClass("guideme.internal.shaded.lucene.index.IndexReader");
                Class<?> searcherClass =
                        transformedGuideMeLoader.loadClass("guideme.internal.shaded.lucene.search.IndexSearcher");
                Class<?> queryClass =
                        transformedGuideMeLoader.loadClass("guideme.internal.shaded.lucene.search.Query");
                Class<?> highlighterClass =
                        transformedGuideMeLoader.loadClass("guideme.internal.shaded.lucene.search.highlight.Highlighter");
                Class<?> queryScorerClass =
                        transformedGuideMeLoader.loadClass("guideme.internal.shaded.lucene.search.highlight.QueryScorer");
                Class<?> scorerClass =
                        transformedGuideMeLoader.loadClass("guideme.internal.shaded.lucene.search.highlight.Scorer");

                Object analyzer = wrapperClass.getDeclaredConstructor().newInstance();
                Object dir = dirClass.getDeclaredConstructor().newInstance();
                Object iwc = iwcClass.getConstructor(luceneAnalyzer).newInstance(analyzer);
                Object writer = iwClass.getConstructor(baseDirClass, iwcClass).newInstance(dir, iwc);
                Object storeYes = Enum.valueOf(fieldStoreClass.asSubclass(Enum.class), "YES");
                Constructor<?> textFieldCtor =
                        textFieldClass.getConstructor(String.class, String.class, fieldStoreClass);
                Method addField = docClass.getMethod("add", indexableFieldClass);
                Method addDoc = iwClass.getMethod("addDocument", Iterable.class);

                Object cnDoc1 = docClass.getDeclaredConstructor().newInstance();
                addField.invoke(cnDoc1, textFieldCtor.newInstance("page_title_cn", "ME 驱动器", storeYes));
                addField.invoke(cnDoc1, textFieldCtor.newInstance("page_text_cn", "用于存放存储元件的设备，支持红石控制。", storeYes));
                addDoc.invoke(writer, cnDoc1);

                Object cnDoc2 = docClass.getDeclaredConstructor().newInstance();
                addField.invoke(cnDoc2, textFieldCtor.newInstance("page_title_cn", "分子装配室", storeYes));
                addField.invoke(cnDoc2, textFieldCtor.newInstance("page_text_cn", "用于自动合成配方中的赛特斯石英晶体。", storeYes));
                addDoc.invoke(writer, cnDoc2);

                Object enDoc = docClass.getDeclaredConstructor().newInstance();
                addField.invoke(enDoc, textFieldCtor.newInstance("page_title_en", "ME Controller", storeYes));
                addField.invoke(enDoc, textFieldCtor.newInstance("page_text_en", "Routing heart of an ME Network.", storeYes));
                addDoc.invoke(writer, enDoc);
                iwClass.getMethod("close").invoke(writer);

                Object reader = dirReaderClass.getMethod("open", baseDirClass).invoke(null, dir);
                Object searcher = searcherClass.getConstructor(indexReaderClass).newInstance(reader);
                Method searchMethod = searcherClass.getMethod("search", queryClass, int.class);
                Method parseMethod =
                        queryParserClass.getMethod("parse", String.class, luceneAnalyzer, Collection.class);
                Method getBestFragment =
                        highlighterClass.getMethod("getBestFragment", luceneAnalyzer, String.class, String.class);

                Object qDrive = parseMethod.invoke(null, "qudongqi", analyzer, List.of("en", "cn"));
                assertEquals(1, totalHits(searchMethod.invoke(searcher, qDrive, 10)), "qDrive=" + qDrive);

                Object qInitials = parseMethod.invoke(null, "qdq", analyzer, List.of("en", "cn"));
                assertEquals(1, totalHits(searchMethod.invoke(searcher, qInitials, 10)), "qInitials=" + qInitials);

                Object qFuzzy = parseMethod.invoke(null, "zhuangpeisi", analyzer, List.of("en", "cn"));
                assertEquals(1, totalHits(searchMethod.invoke(searcher, qFuzzy, 10)), "qFuzzy=" + qFuzzy);

                Object qBody = parseMethod.invoke(null, "saitesi", analyzer, List.of("en", "cn"));
                assertEquals(1, totalHits(searchMethod.invoke(searcher, qBody, 10)), "qBody=" + qBody);
                Object scorer = queryScorerClass.getConstructor(queryClass).newInstance(qBody);
                Object highlighter = highlighterClass.getConstructor(scorerClass).newInstance(scorer);
                String fragment =
                        (String) getBestFragment.invoke(highlighter, analyzer, "page_text_cn", "用于自动合成配方中的赛特斯石英晶体。");
                assertTrue(fragment != null && fragment.contains("<B>"), "Expected highlighted fragment, got: " + fragment);

                Object qEn = parseMethod.invoke(null, "controller", analyzer, List.of("en", "cn"));
                assertEquals(1, totalHits(searchMethod.invoke(searcher, qEn, 10)), "qEn=" + qEn);

                indexReaderClass.getMethod("close").invoke(reader);
            }
        }
    }

    @Test
    void arsNouveauTransformerAndLucene10EndToEndSupportsPinyinFuzzyAndChinese() throws Exception {
        assumeTrue(Files.isRegularFile(ARS_NOUVEAU_JAR), "Real ars_nouveau-1.21.1-5.13.3.jar not present");

        ShadowLuceneTransformer transformer = newConfiguredTransformer();
        String searchInternal = "com/hollingsworth/arsnouveau/api/documentation/search/Search";
        assertTrue(transformer.accept(searchInternal));

        byte[] transformedSearchBytes;
        try (URLClassLoader rawArsLoader =
                new URLClassLoader(new URL[] {ARS_NOUVEAU_JAR.toUri().toURL()}, ClassLoader.getPlatformClassLoader())) {
            try (InputStream in = rawArsLoader.getResourceAsStream(searchInternal + ".class")) {
                ClassReader reader = new ClassReader(in.readAllBytes());
                ClassNode node = new ClassNode();
                reader.accept(node, 0);
                transformer.transform(node);
                assertTrue(
                        node.methods.stream().anyMatch(m -> m.name.equals("jech$orig$initSearchIndex")),
                        "Expected initSearchIndex wrapper");
                ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
                node.accept(writer);
                transformedSearchBytes = writer.toByteArray();
            }
        }

        try (URLClassLoader arsLoader =
                new URLClassLoader(new URL[] {ARS_NOUVEAU_JAR.toUri().toURL()}, ClassLoader.getPlatformClassLoader())) {
            String lucenePkg = "org.apache.lucene.ars_nouveau";
            Class<?> luceneAnalyzer = arsLoader.loadClass(lucenePkg + ".analysis.Analyzer");
            Class<?> cjkAnalyzerClass = arsLoader.loadClass(lucenePkg + ".analysis.cjk.CJKAnalyzer");
            Class<?> standardAnalyzerClass = arsLoader.loadClass(lucenePkg + ".analysis.standard.StandardAnalyzer");
            Class<?> englishAnalyzerClass = arsLoader.loadClass(lucenePkg + ".analysis.en.EnglishAnalyzer");
            Class<?> perFieldClass =
                    arsLoader.loadClass(lucenePkg + ".analysis.miscellaneous.PerFieldAnalyzerWrapper");
            Class<?> dirClass = arsLoader.loadClass(lucenePkg + ".store.ByteBuffersDirectory");
            Class<?> baseDirClass = arsLoader.loadClass(lucenePkg + ".store.Directory");
            Class<?> iwcClass = arsLoader.loadClass(lucenePkg + ".index.IndexWriterConfig");
            Class<?> iwClass = arsLoader.loadClass(lucenePkg + ".index.IndexWriter");
            Class<?> docClass = arsLoader.loadClass(lucenePkg + ".document.Document");
            Class<?> textFieldClass = arsLoader.loadClass(lucenePkg + ".document.TextField");
            Class<?> fieldStoreClass = arsLoader.loadClass(lucenePkg + ".document.Field$Store");
            Class<?> indexableFieldClass = arsLoader.loadClass(lucenePkg + ".index.IndexableField");
            Class<?> dirReaderClass = arsLoader.loadClass(lucenePkg + ".index.DirectoryReader");
            Class<?> indexReaderClass = arsLoader.loadClass(lucenePkg + ".index.IndexReader");
            Class<?> searcherClass = arsLoader.loadClass(lucenePkg + ".search.IndexSearcher");
            Class<?> queryClass = arsLoader.loadClass(lucenePkg + ".search.Query");
            Class<?> mfqpClass = arsLoader.loadClass(lucenePkg + ".queryparser.classic.MultiFieldQueryParser");
            Class<?> queryBuilderClass = arsLoader.loadClass(lucenePkg + ".util.QueryBuilder");
            Class<?> boolBuilderClass = arsLoader.loadClass(lucenePkg + ".search.BooleanQuery$Builder");
            Class<?> occurClass = arsLoader.loadClass(lucenePkg + ".search.BooleanClause$Occur");

            Object origCjk = cjkAnalyzerClass.getDeclaredConstructor().newInstance();
            Object phonInAnalyzer = ShadowLuceneHooks.replaceAnalyzer(origCjk, lucenePkg);
            assertTrue(luceneAnalyzer.isInstance(phonInAnalyzer));

            Object english = englishAnalyzerClass.getDeclaredConstructor().newInstance();
            Object perField =
                    perFieldClass
                            .getConstructor(luceneAnalyzer, Map.class)
                            .newInstance(
                                    standardAnalyzerClass.getDeclaredConstructor().newInstance(),
                                    Map.of(
                                            "title", english,
                                            "tags", english,
                                            "titleCjk", phonInAnalyzer,
                                            "tagsCjk", phonInAnalyzer));

            Object dir = dirClass.getDeclaredConstructor().newInstance();
            Object iwc = iwcClass.getConstructor(luceneAnalyzer).newInstance(perField);
            Object writer = iwClass.getConstructor(baseDirClass, iwcClass).newInstance(dir, iwc);
            Object storeYes = Enum.valueOf(fieldStoreClass.asSubclass(Enum.class), "YES");
            Object storeNo = Enum.valueOf(fieldStoreClass.asSubclass(Enum.class), "NO");
            Constructor<?> textFieldCtor =
                    textFieldClass.getConstructor(String.class, String.class, fieldStoreClass);
            Method addField = docClass.getMethod("add", indexableFieldClass);
            Method addDoc = iwClass.getMethod("addDocument", Iterable.class);

            String[][] entries = {
                {"火球", "火焰 魔符"},
                {"源质罐", "存储 魔源"},
                {"附魔装置", "合成 仪式"},
                {"Source Jar", "storage mana"}
            };
            for (String[] entry : entries) {
                Object doc = docClass.getDeclaredConstructor().newInstance();
                addField.invoke(doc, textFieldCtor.newInstance("title", entry[0], storeYes));
                addField.invoke(doc, textFieldCtor.newInstance("titleCjk", entry[0], storeNo));
                addField.invoke(doc, textFieldCtor.newInstance("tags", entry[1], storeYes));
                addField.invoke(doc, textFieldCtor.newInstance("tagsCjk", entry[1], storeNo));
                addDoc.invoke(writer, doc);
            }
            iwClass.getMethod("close").invoke(writer);

            Object reader = dirReaderClass.getMethod("open", baseDirClass).invoke(null, dir);
            Object searcher = searcherClass.getConstructor(indexReaderClass).newInstance(reader);
            Method searchMethod = searcherClass.getMethod("search", queryClass, int.class);
            Object mfqp =
                    mfqpClass
                            .getConstructor(String[].class, luceneAnalyzer, Map.class)
                            .newInstance(
                                    new String[] {"title", "tags"},
                                    perField,
                                    Map.of("title", 4.0f, "tags", 2.0f));
            Method parseMethod = mfqpClass.getMethod("parse", String.class);

            String fieldsSpec = "titleCjk:4.0,tagsCjk:2.0";

            Object qPinyin =
                    ShadowLuceneHooks.enhanceQuery(
                            parseMethod.invoke(mfqp, "huoqiu"), "huoqiu", null, null, lucenePkg, fieldsSpec, true);
            assertTopHitAboveThreshold(searchMethod.invoke(searcher, qPinyin, 10), 1, 0.5f, "huoqiu");

            Object qInitials =
                    ShadowLuceneHooks.enhanceQuery(
                            parseMethod.invoke(mfqp, "fmzz"), "fmzz", null, null, lucenePkg, fieldsSpec, true);
            assertTopHitAboveThreshold(searchMethod.invoke(searcher, qInitials, 10), 1, 0.5f, "fmzz");

            Object qFuzzy =
                    ShadowLuceneHooks.enhanceQuery(
                            parseMethod.invoke(mfqp, "yuanziguan"), "yuanziguan", null, null, lucenePkg, fieldsSpec, true);
            assertTopHitAboveThreshold(searchMethod.invoke(searcher, qFuzzy, 10), 1, 0.5f, "yuanziguan");

            Object qTag =
                    ShadowLuceneHooks.enhanceQuery(
                            parseMethod.invoke(mfqp, "mofu"), "mofu", null, null, lucenePkg, fieldsSpec, true);
            assertTopHitAboveThreshold(searchMethod.invoke(searcher, qTag, 10), 1, 0.5f, "mofu");

            Object qb = queryBuilderClass.getConstructor(luceneAnalyzer).newInstance(phonInAnalyzer);
            Object phrase =
                    queryBuilderClass
                            .getMethod("createPhraseQuery", String.class, String.class)
                            .invoke(qb, "titleCjk", "火球");
            Object boolBuilder = boolBuilderClass.getDeclaredConstructor().newInstance();
            Object must = Enum.valueOf(occurClass.asSubclass(Enum.class), "MUST");
            boolBuilderClass.getMethod("add", queryClass, occurClass).invoke(boolBuilder, phrase, must);
            Object qCjk = boolBuilderClass.getMethod("build").invoke(boolBuilder);
            assertTopHitAboveThreshold(searchMethod.invoke(searcher, qCjk, 10), 1, 0.5f, "火球");

            Object qEn =
                    ShadowLuceneHooks.enhanceQuery(
                            parseMethod.invoke(mfqp, "source"), "source", null, null, lucenePkg, fieldsSpec, true);
            assertTopHitAboveThreshold(searchMethod.invoke(searcher, qEn, 10), 1, 0.5f, "source");

            indexReaderClass.getMethod("close").invoke(reader);
        }

        assertTrue(transformedSearchBytes.length > 0);
    }

    @Test
    void transformerDefaultsLucenePackageToStandardOrgApacheLuceneWhenOmitted() {
        String nonShadowConfig =
                """
                {
                  "lucene": {
                    "default": [
                      {
                        "id": "unshaded_mod",
                        "analyzers": [
                          {
                            "mode": "wrapReturn",
                            "target": "example.mod.SearchHelper:getAnalyzer(Ljava/lang/String;)Lorg/apache/lucene/analysis/Analyzer;",
                            "fieldArgIndex": 1,
                            "fieldSuffixes": ["_zh"]
                          }
                        ],
                        "queries": [
                          {
                            "mode": "wrapReturn",
                            "target": "example.mod.SearchHelper:parse(Ljava/lang/String;)Lorg/apache/lucene/search/Query;",
                            "queryArgIndex": 0,
                            "fields": [{"name": "title_zh", "boost": 1.0}]
                          }
                        ]
                      }
                    ],
                    "additional": []
                  }
                }
                """;
        ShadowLuceneTransformer transformer = new ShadowLuceneTransformer();
        transformer.init(JsonParser.parseString(nonShadowConfig).getAsJsonObject(), Set.of());
        assertTrue(transformer.accept("example/mod/SearchHelper"));

        ClassNode node = new ClassNode();
        node.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "example/mod/SearchHelper", null, "java/lang/Object", null);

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
                        Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                        "parse",
                        "(Ljava/lang/String;)Lorg/apache/lucene/search/Query;",
                        null,
                        null);
        mv2.visitCode();
        mv2.visitInsn(Opcodes.ACONST_NULL);
        mv2.visitInsn(Opcodes.ARETURN);
        mv2.visitMaxs(1, 1);
        mv2.visitEnd();

        transformer.transform(node);

        boolean sawDefaultLucenePkg =
                node.methods.stream()
                        .flatMap(m -> StreamSupport.stream(m.instructions.spliterator(), false))
                        .filter(LdcInsnNode.class::isInstance)
                        .map(i -> ((LdcInsnNode) i).cst)
                        .anyMatch("org.apache.lucene"::equals);
        assertTrue(sawDefaultLucenePkg, "Expected omitted lucenePackage to default to org.apache.lucene");
    }

    private static void assertTopHitAboveThreshold(
            Object topDocs, int expectedHits, float minScore, String label) throws Exception {
        assertEquals(expectedHits, totalHits(topDocs), "Unexpected hit count for " + label);
        Object[] scoreDocs = (Object[]) topDocs.getClass().getField("scoreDocs").get(topDocs);
        assertTrue(scoreDocs.length > 0, "No scoreDocs for " + label);
        float score = scoreDocs[0].getClass().getField("score").getFloat(scoreDocs[0]);
        assertTrue(score >= minScore, "Score " + score + " below threshold " + minScore + " for " + label);
    }

    private static long totalHits(Object topDocs) throws Exception {
        Object totalHits = topDocs.getClass().getField("totalHits").get(topDocs);
        return (long) totalHits.getClass().getMethod("value").invoke(totalHits);
    }
}
