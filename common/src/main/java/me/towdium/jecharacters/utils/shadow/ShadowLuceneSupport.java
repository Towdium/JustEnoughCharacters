package me.towdium.jecharacters.utils.shadow;

import dev.vfyjxf.phonin.PhonInEngine;
import dev.vfyjxf.phonin.index.PhoneticTokenOptions;
import me.towdium.jecharacters.utils.Match;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ready-to-use Lucene shadow compatibility bridge powered by {@link ShadowClassGenerator} and
 * {@code phonin-lucene}, bound to JECh's live {@link Match#context} engine.
 *
 * <p>Allows mods that shade Apache Lucene (e.g. AE2/GuideME's {@code guideme.internal.shaded.lucene})
 * to obtain genuine instances of their shadowed {@code Analyzer}, {@code TokenFilter}, and {@code
 * Query} classes backed by JECh's active pinyin / fuzzy / shuangpin configuration.
 */
public final class ShadowLuceneSupport {

    private static final String STANDARD_LUCENE_PKG = "org.apache.lucene";
    private static final String PHONIN_LUCENE_PKG = "dev.vfyjxf.phonin.lucene";
    private static final String[] TEMPLATE_CLASSES = {
        "PhonInTokenizer",
        "PhonInTokenFilter",
        "PhonInAnalyzer",
        "PhonInAnalyzer$LowerCaseTokenFilter",
        "PhonInQueryBuilder",
        "PhonInQueryBuilder$QueryTerm"
    };

    private static final ConcurrentHashMap<CacheKey, ShadowLuceneSupport> SUPPORT_CACHE =
            new ConcurrentHashMap<>();

    private final String shadowedLucenePackage;
    private final ShadowClassGenerator.GeneratedBundle bundle;
    private final MethodHandle newAnalyzerHandle;
    private final MethodHandle newTokenFilterHandle;
    private final MethodHandle newQueryBuilderHandle;
    private final MethodHandle buildSingleFieldHandle;
    private final MethodHandle buildMultiFieldHandle;

    private ShadowLuceneSupport(
            String shadowedLucenePackage,
            String generatedPackage,
            ShadowClassGenerator.GeneratedBundle bundle)
            throws ReflectiveOperationException {
        this.shadowedLucenePackage = shadowedLucenePackage;
        this.bundle = bundle;

        ClassLoader loader = bundle.classLoader();
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();

        Class<?> analyzerClass = loader.loadClass(generatedPackage + ".PhonInAnalyzer");
        Class<?> filterClass = loader.loadClass(generatedPackage + ".PhonInTokenFilter");
        Class<?> qbClass = loader.loadClass(generatedPackage + ".PhonInQueryBuilder");
        Class<?> tokenStreamClass = loader.loadClass(shadowedLucenePackage + ".analysis.TokenStream");
        Class<?> queryClass = loader.loadClass(shadowedLucenePackage + ".search.Query");

        this.newAnalyzerHandle =
                lookup.findConstructor(
                        analyzerClass,
                        MethodType.methodType(
                                void.class, PhonInEngine.class, PhoneticTokenOptions.class));
        this.newTokenFilterHandle =
                lookup.findConstructor(
                        filterClass,
                        MethodType.methodType(
                                void.class,
                                tokenStreamClass,
                                PhonInEngine.class,
                                PhoneticTokenOptions.class));
        this.newQueryBuilderHandle =
                lookup.findConstructor(
                        qbClass,
                        MethodType.methodType(void.class, PhonInEngine.class, boolean.class));
        this.buildSingleFieldHandle =
                lookup.findVirtual(
                        qbClass,
                        "build",
                        MethodType.methodType(queryClass, String.class, String.class));
        this.buildMultiFieldHandle =
                lookup.findVirtual(
                        qbClass,
                        "build",
                        MethodType.methodType(
                                queryClass, String[].class, float[].class, String.class));
    }

    /**
     * Obtain (or generate and cache) Lucene shadow support targeting {@code shadowedLucenePackage}
     * (e.g. {@code "guideme.internal.shaded.lucene"}) loaded by {@code hostClassLoader}.
     */
    public static ShadowLuceneSupport forPackage(
            String shadowedLucenePackage, ClassLoader hostClassLoader) {
        Objects.requireNonNull(shadowedLucenePackage, "shadowedLucenePackage");
        Objects.requireNonNull(hostClassLoader, "hostClassLoader");
        String cleanPkg = stripTrailingDot(shadowedLucenePackage.trim());
        return SUPPORT_CACHE.computeIfAbsent(
                new CacheKey(cleanPkg, hostClassLoader), ShadowLuceneSupport::create);
    }

    /**
     * Convenience factory for Applied Energistics 2's GuideME ({@code
     * guideme.internal.shaded.lucene}).
     */
    public static ShadowLuceneSupport forGuideMe(ClassLoader guideMeClassLoader) {
        return forPackage("guideme.internal.shaded.lucene", guideMeClassLoader);
    }

    public String shadowedLucenePackage() {
        return shadowedLucenePackage;
    }

    public ShadowClassGenerator.GeneratedBundle bundle() {
        return bundle;
    }

    /** Create a shadowed Lucene {@code Analyzer} bound to JECh's live {@link Match#context}. */
    public Object newAnalyzer() {
        return newAnalyzer(Match.context, PhoneticTokenOptions.forLuceneIndex());
    }

    public Object newAnalyzer(PhoneticTokenOptions options) {
        return newAnalyzer(Match.context, options);
    }

    public Object newAnalyzer(PhonInEngine engine, PhoneticTokenOptions options) {
        try {
            return newAnalyzerHandle.invoke(engine, options);
        } catch (Throwable t) {
            throw new IllegalStateException("Failed to instantiate shadowed PhonInAnalyzer", t);
        }
    }

    /** Create a shadowed Lucene {@code TokenFilter} bound to JECh's live {@link Match#context}. */
    public Object newTokenFilter(Object upstreamTokenStream) {
        return newTokenFilter(upstreamTokenStream, Match.context, PhoneticTokenOptions.forLuceneIndex());
    }

    public Object newTokenFilter(
            Object upstreamTokenStream, PhonInEngine engine, PhoneticTokenOptions options) {
        try {
            return newTokenFilterHandle.invoke(upstreamTokenStream, engine, options);
        } catch (Throwable t) {
            throw new IllegalStateException("Failed to instantiate shadowed PhonInTokenFilter", t);
        }
    }

    /** Build a shadowed Lucene {@code Query} using JECh's live {@link Match#context}. */
    public Object buildQuery(boolean allowPrefix, String field, String queryText) {
        return buildQuery(Match.context, allowPrefix, field, queryText);
    }

    public Object buildQuery(
            PhonInEngine engine, boolean allowPrefix, String field, String queryText) {
        try {
            Object qb = newQueryBuilderHandle.invoke(engine, allowPrefix);
            return buildSingleFieldHandle.invoke(qb, field, queryText);
        } catch (Throwable t) {
            throw new IllegalStateException("Failed to build shadowed Lucene Query", t);
        }
    }

    /** Build a shadowed multi-field Lucene {@code Query} using JECh's live {@link Match#context}. */
    public Object buildQuery(
            boolean allowPrefix, String[] fields, float[] boosts, String queryText) {
        return buildQuery(Match.context, allowPrefix, fields, boosts, queryText);
    }

    public Object buildQuery(
            PhonInEngine engine,
            boolean allowPrefix,
            String[] fields,
            float[] boosts,
            String queryText) {
        try {
            Object qb = newQueryBuilderHandle.invoke(engine, allowPrefix);
            return buildMultiFieldHandle.invoke(qb, fields, boosts, queryText);
        } catch (Throwable t) {
            throw new IllegalStateException("Failed to build shadowed multi-field Lucene Query", t);
        }
    }

    private static ShadowLuceneSupport create(CacheKey key) {
        String hash = Integer.toHexString(key.shadowedPackage.hashCode());
        String generatedPackage = "me.towdium.jecharacters.generated.lucene.r" + hash;
        ClassLoader templateSource = PhonInEngine.class.getClassLoader();

        ShadowClassGenerator.GeneratedBundle bundle =
                ShadowClassGenerator.getOrCreate(
                        "lucene:" + key.shadowedPackage,
                        key.hostClassLoader,
                        () -> {
                            ShadowClassGenerator.Builder builder =
                                    ShadowClassGenerator.builder(key.hostClassLoader)
                                            .bridgeDelegateLoader(ShadowLuceneSupport.class.getClassLoader());
                            if (!STANDARD_LUCENE_PKG.equals(key.shadowedPackage)) {
                                builder.remapPackage(STANDARD_LUCENE_PKG, key.shadowedPackage);
                            }
                            return builder.remapPackage(PHONIN_LUCENE_PKG, generatedPackage)
                                    .addTemplateClasses(
                                            templateSource, PHONIN_LUCENE_PKG, TEMPLATE_CLASSES)
                                    .build();
                        });
        try {
            return new ShadowLuceneSupport(key.shadowedPackage, generatedPackage, bundle);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(
                    "Failed to initialize ShadowLuceneSupport for " + key.shadowedPackage, e);
        }
    }

    private static String stripTrailingDot(String s) {
        while (s.endsWith(".")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private static final class CacheKey {
        final String shadowedPackage;
        final ClassLoader hostClassLoader;

        CacheKey(String shadowedPackage, ClassLoader hostClassLoader) {
            this.shadowedPackage = shadowedPackage;
            this.hostClassLoader = hostClassLoader;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof CacheKey that)) return false;
            return shadowedPackage.equals(that.shadowedPackage)
                    && hostClassLoader == that.hostClassLoader;
        }

        @Override
        public int hashCode() {
            return 31 * shadowedPackage.hashCode() + System.identityHashCode(hostClassLoader);
        }
    }
}
