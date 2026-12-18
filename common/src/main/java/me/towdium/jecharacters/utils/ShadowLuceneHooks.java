package me.towdium.jecharacters.utils;

import me.towdium.jecharacters.utils.shadow.ShadowLuceneSupport;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Data-driven runtime hooks invoked by {@code ShadowLuceneTransformer} to bridge mods that shade
 * Apache Lucene (e.g. GuideME, Ars Nouveau) with JECh's live {@link ShadowLuceneSupport}.
 */
public final class ShadowLuceneHooks {

    private static final Logger LOGGER = LogManager.getLogger("JechShadowLucene");

    private static final ConcurrentHashMap<BridgeKey, LuceneBridge> BRIDGES =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, FieldSpec[]> FIELD_SPEC_CACHE =
            new ConcurrentHashMap<>();
    private static final AtomicBoolean LOGGED_ANALYZER_ERROR = new AtomicBoolean(false);
    private static final AtomicBoolean LOGGED_QUERY_ERROR = new AtomicBoolean(false);

    private ShadowLuceneHooks() {}

    /**
     * Replaces a shadowed Lucene {@code Analyzer} unconditionally (used for static analyzer fields
     * such as Ars Nouveau's {@code Search.cjkAnalyzer}).
     */
    public static Object replaceAnalyzer(Object originalAnalyzer, String lucenePackage) {
        return wrapAnalyzer(originalAnalyzer, null, lucenePackage, "");
    }

    /**
     * Conditionally replaces a shadowed Lucene {@code Analyzer} returned for {@code fieldName}.
     * {@code filterSpec} supports {@code ""} (always), {@code "suffix:_cn,_zh"}, or {@code
     * "exact:titleCjk,tagsCjk"}.
     */
    public static Object wrapAnalyzer(
            Object originalAnalyzer, String fieldName, String lucenePackage, String filterSpec) {
        if (originalAnalyzer == null || lucenePackage == null || lucenePackage.isEmpty()) {
            return originalAnalyzer;
        }
        if (!matchesFieldFilter(fieldName, filterSpec)) {
            return originalAnalyzer;
        }
        try {
            ClassLoader cl = originalAnalyzer.getClass().getClassLoader();
            if (cl == null) {
                return originalAnalyzer;
            }
            return bridgeFor(cl, lucenePackage).support.newAnalyzer();
        } catch (Throwable t) {
            if (LOGGED_ANALYZER_ERROR.compareAndSet(false, true)) {
                LOGGER.error(
                        "Failed to wrap shaded Lucene analyzer for {}; falling back to default",
                        lucenePackage,
                        t);
            }
            return originalAnalyzer;
        }
    }

    /**
     * Augments a shadowed Lucene {@code Query} with a live {@code PhonInQueryBuilder} clause.
     * {@code fieldsSpec} is a comma-separated list of {@code fieldOrTemplate:boost} entries (e.g.
     * {@code "page_title_{lang}:1.2,page_text_{lang}:1.0"} or {@code "titleCjk:4.0,tagsCjk:2.0"}).
     */
    public static Object enhanceQuery(
            Object originalQuery,
            String queryText,
            Object analyzerOrNull,
            Collection<?> languagesOrNull,
            String lucenePackage,
            String fieldsSpec,
            boolean allowPrefix) {
        if (originalQuery == null
                || queryText == null
                || queryText.isBlank()
                || lucenePackage == null
                || lucenePackage.isEmpty()
                || fieldsSpec == null
                || fieldsSpec.isEmpty()) {
            return originalQuery;
        }
        FieldSpec[] specs = parseFieldSpecs(fieldsSpec);
        if (specs.length == 0) {
            return originalQuery;
        }

        String[] fields;
        float[] boosts;
        if (languagesOrNull != null) {
            List<String> chineseLangs = collectChineseLanguages(languagesOrNull);
            if (chineseLangs.isEmpty()) {
                return originalQuery;
            }
            fields = new String[chineseLangs.size() * specs.length];
            boosts = new float[chineseLangs.size() * specs.length];
            int idx = 0;
            for (String lang : chineseLangs) {
                for (FieldSpec spec : specs) {
                    fields[idx] = spec.nameTemplate.replace("{lang}", lang);
                    boosts[idx] = spec.boost;
                    idx++;
                }
            }
        } else {
            fields = new String[specs.length];
            boosts = new float[specs.length];
            for (int i = 0; i < specs.length; i++) {
                fields[i] = specs[i].nameTemplate;
                boosts[i] = specs[i].boost;
            }
        }

        try {
            ClassLoader cl =
                    analyzerOrNull != null
                            ? analyzerOrNull.getClass().getClassLoader()
                            : originalQuery.getClass().getClassLoader();
            if (cl == null) {
                return originalQuery;
            }
            LuceneBridge bridge = bridgeFor(cl, lucenePackage);
            Object phonInQuery = bridge.support.buildQuery(allowPrefix, fields, boosts, queryText);
            if (phonInQuery == null) {
                return originalQuery;
            }
            return bridge.combineShould(originalQuery, phonInQuery);
        } catch (Throwable t) {
            if (LOGGED_QUERY_ERROR.compareAndSet(false, true)) {
                LOGGER.error(
                        "Failed to enhance shaded Lucene query for {}; using original query",
                        lucenePackage,
                        t);
            }
            return originalQuery;
        }
    }

    static boolean matchesFieldFilter(String fieldName, String filterSpec) {
        if (filterSpec == null || filterSpec.isEmpty()) {
            return true;
        }
        if (fieldName == null) {
            return false;
        }
        if (filterSpec.startsWith("suffix:")) {
            String lower = fieldName.toLowerCase(Locale.ROOT);
            for (String suffix : filterSpec.substring("suffix:".length()).split(",")) {
                if (!suffix.isEmpty() && lower.endsWith(suffix.toLowerCase(Locale.ROOT))) {
                    return true;
                }
            }
            return false;
        }
        if (filterSpec.startsWith("exact:")) {
            for (String exact : filterSpec.substring("exact:".length()).split(",")) {
                if (!exact.isEmpty() && fieldName.equals(exact)) {
                    return true;
                }
            }
            return false;
        }
        return true;
    }

    static List<String> collectChineseLanguages(Collection<?> languages) {
        List<String> result = new ArrayList<>(1);
        for (Object item : languages) {
            if (!(item instanceof String lang)) {
                continue;
            }
            String lower = lang.toLowerCase(Locale.ROOT);
            if (lower.equals("cn") || lower.equals("zh") || lower.startsWith("zh_")) {
                result.add(lang);
            }
        }
        return result;
    }

    private static FieldSpec[] parseFieldSpecs(String fieldsSpec) {
        return FIELD_SPEC_CACHE.computeIfAbsent(
                fieldsSpec,
                spec -> {
                    String[] parts = spec.split(",");
                    List<FieldSpec> list = new ArrayList<>(parts.length);
                    for (String part : parts) {
                        String trimmed = part.trim();
                        if (trimmed.isEmpty()) continue;
                        int colon = trimmed.lastIndexOf(':');
                        if (colon > 0 && colon < trimmed.length() - 1) {
                            String name = trimmed.substring(0, colon).trim();
                            float boost = Float.parseFloat(trimmed.substring(colon + 1).trim());
                            list.add(new FieldSpec(name, boost));
                        } else {
                            list.add(new FieldSpec(trimmed, 1.0f));
                        }
                    }
                    return list.toArray(new FieldSpec[0]);
                });
    }

    private static LuceneBridge bridgeFor(ClassLoader hostLoader, String lucenePackage) {
        return BRIDGES.computeIfAbsent(new BridgeKey(lucenePackage, hostLoader), LuceneBridge::create);
    }

    private record FieldSpec(String nameTemplate, float boost) {}

    private static final class BridgeKey {
        final String lucenePackage;
        final ClassLoader hostLoader;

        BridgeKey(String lucenePackage, ClassLoader hostLoader) {
            this.lucenePackage = lucenePackage;
            this.hostLoader = hostLoader;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof BridgeKey that)) return false;
            return lucenePackage.equals(that.lucenePackage) && hostLoader == that.hostLoader;
        }

        @Override
        public int hashCode() {
            return 31 * lucenePackage.hashCode() + System.identityHashCode(hostLoader);
        }
    }

    private static final class LuceneBridge {
        final ShadowLuceneSupport support;
        final MethodHandle newBooleanBuilder;
        final MethodHandle addClause;
        final MethodHandle buildBooleanQuery;
        final Object occurShould;

        private LuceneBridge(
                ShadowLuceneSupport support,
                MethodHandle newBooleanBuilder,
                MethodHandle addClause,
                MethodHandle buildBooleanQuery,
                Object occurShould) {
            this.support = support;
            this.newBooleanBuilder = newBooleanBuilder;
            this.addClause = addClause;
            this.buildBooleanQuery = buildBooleanQuery;
            this.occurShould = occurShould;
        }

        static LuceneBridge create(BridgeKey key) {
            try {
                ClassLoader hostLoader = key.hostLoader;
                String pkg = key.lucenePackage;
                ShadowLuceneSupport support = ShadowLuceneSupport.forPackage(pkg, hostLoader);

                Class<?> queryClass = hostLoader.loadClass(pkg + ".search.Query");
                Class<?> boolQueryClass = hostLoader.loadClass(pkg + ".search.BooleanQuery");
                Class<?> builderClass = hostLoader.loadClass(pkg + ".search.BooleanQuery$Builder");
                Class<?> occurClass = hostLoader.loadClass(pkg + ".search.BooleanClause$Occur");

                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                MethodHandle newBuilder =
                        lookup.findConstructor(builderClass, MethodType.methodType(void.class));
                MethodHandle add =
                        lookup.findVirtual(
                                builderClass,
                                "add",
                                MethodType.methodType(builderClass, queryClass, occurClass));
                MethodHandle build =
                        lookup.findVirtual(
                                builderClass, "build", MethodType.methodType(boolQueryClass));
                @SuppressWarnings({"unchecked", "rawtypes"})
                Object should = Enum.valueOf((Class<? extends Enum>) occurClass, "SHOULD");

                LOGGER.info("Initialized PhonIn ShadowLucene bridge for {}", pkg);
                return new LuceneBridge(support, newBuilder, add, build, should);
            } catch (Throwable t) {
                throw new IllegalStateException(
                        "Failed to initialize ShadowLucene bridge for " + key.lucenePackage, t);
            }
        }

        Object combineShould(Object q1, Object q2) throws Throwable {
            Object builder = newBooleanBuilder.invoke();
            addClause.invoke(builder, q1, occurShould);
            addClause.invoke(builder, q2, occurShould);
            return buildBooleanQuery.invoke(builder);
        }
    }
}
