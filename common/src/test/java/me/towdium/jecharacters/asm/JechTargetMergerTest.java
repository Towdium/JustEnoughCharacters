package me.towdium.jecharacters.asm;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import me.towdium.jecharacters.asm.transformers.ContainsTransformer;
import me.towdium.jecharacters.asm.transformers.RegExpTransformer;
import me.towdium.jecharacters.asm.transformers.ShadowLuceneTransformer;
import me.towdium.jecharacters.asm.transformers.StartsWithTransformer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JechTargetMergerTest {

    private static JsonObject baseTargets(String suffixClassName) {
        JsonObject root = new JsonObject();
        root.addProperty("suffixClassName", suffixClassName);
        root.add("removals", new JsonArray());
        for (String sec : new String[]{"contains", "equals", "suffix", "regExp", "startsWith", "lucene"}) {
            JsonObject obj = new JsonObject();
            obj.add("default", new JsonArray());
            obj.add("additional", new JsonArray());
            root.add(sec, obj);
        }
        root.getAsJsonObject("contains").getAsJsonArray("default")
                .add("com.legacy.mod.OldScreen:match(Ljava/lang/String;)Z");
        return root;
    }

    @Test
    void mergesFlatArraysAliasesLuceneRemovalsAndFeedsTransformers() {
        JsonObject targets = baseTargets("net/minecraft/client/searchtree/SuffixArray");
        JechTargetMerger.CompatContext ctx = new JechTargetMerger.CompatContext(
                "neoforge",
                JechTargetMerger.detectMapping(targets),
                new HashSet<>(Arrays.asList("example_mod", "dep_mod")),
                cls -> "com.example.search.PresentClass".equals(cls)
        );

        String modJson = "{\n"
                + "  \"schemaVersion\": 1,\n"
                + "  \"conditions\": {\n"
                + "    \"loaders\": [\"neoforge\"],\n"
                + "    \"mappings\": [\"mojang\"],\n"
                + "    \"modsLoaded\": [\"dep_mod\"],\n"
                + "    \"modsAbsent\": [\"conflict_mod\"],\n"
                + "    \"classesPresent\": [\"com.example.search.PresentClass\"]\n"
                + "  },\n"
                + "  \"contains\": [\n"
                + "    \"com.example.search.ScreenA:filter(Ljava/lang/String;)Z\",\n"
                + "    \"com.example.search.ScreenA:filter(Ljava/lang/String;)Z\",\n"
                + "    \"broken-no-colon\"\n"
                + "  ],\n"
                + "  \"regex\": [\"com.example.search.ScreenB:matchRegex(Ljava/lang/String;)Z\"],\n"
                + "  \"startswith\": [\"com.example.search.ScreenC:prefix(Ljava/lang/String;)Z\"],\n"
                + "  \"shadowLucene\": [\n"
                + "    {\n"
                + "      \"id\": \"example_lucene\",\n"
                + "      \"lucenePackage\": \"com.example.shaded.lucene\",\n"
                + "      \"analyzers\": [\n"
                + "        {\n"
                + "          \"mode\": \"wrapReturn\",\n"
                + "          \"target\": \"com.example.search.AnalyzerBox:get(Ljava/lang/String;)Lcom/example/shaded/lucene/analysis/Analyzer;\"\n"
                + "        }\n"
                + "      ]\n"
                + "    }\n"
                + "  ],\n"
                + "  \"removals\": [\"com.legacy.mod.OldScreen:match(Ljava/lang/String;)Z\"]\n"
                + "}\n";

        List<String> warnings = new ArrayList<>();
        JechTargetMerger.MergeStats stats = JechTargetMerger.mergeCompatJson(
                targets, "example_mod", "META-INF/jecharacters.json", modJson, ctx, null, warnings::add);

        assertEquals(3, stats.methodTargetsAdded);
        assertEquals(1, stats.luceneRulesAdded);
        assertEquals(1, stats.removalsAdded);
        assertEquals(1, stats.skippedEntries);
        assertFalse(warnings.isEmpty());

        ContainsTransformer contains = new ContainsTransformer();
        RegExpTransformer regExp = new RegExpTransformer();
        StartsWithTransformer startsWith = new StartsWithTransformer();
        ShadowLuceneTransformer lucene = new ShadowLuceneTransformer();
        JechClassTransformer jct = new JechClassTransformer(
                Arrays.asList(contains, regExp, startsWith, lucene), targets);

        assertTrue(contains.accept("com/example/search/ScreenA"));
        assertFalse(contains.accept("com/legacy/mod/OldScreen"));
        assertTrue(regExp.accept("com/example/search/ScreenB"));
        assertTrue(startsWith.accept("com/example/search/ScreenC"));
        assertTrue(lucene.accept("com/example/search/AnalyzerBox"));
        assertEquals(4, jct.getTransformers().size());
    }

    @Test
    void evaluatesConditionalMultiBlockEntriesByMappingAndLoader() {
        JsonObject targets = baseTargets("net/minecraft/class_1128");
        assertEquals("intermediary", JechTargetMerger.detectMapping(targets));

        JechTargetMerger.CompatContext fabricIntermediary = new JechTargetMerger.CompatContext(
                "fabric", "intermediary", Collections.singleton("my_mod"), null);

        String multiMappingJson = "{\n"
                + "  \"entries\": [\n"
                + "    {\n"
                + "      \"conditions\": { \"mappings\": [\"mojang\"] },\n"
                + "      \"contains\": [\"com.example.ItemFilter:matches(Lnet/minecraft/world/item/ItemStack;Ljava/lang/String;)Z\"]\n"
                + "    },\n"
                + "    {\n"
                + "      \"conditions\": { \"loaders\": [\"fabric\"], \"mappings\": [\"intermediary\"] },\n"
                + "      \"contains\": [\"com.example.ItemFilter:matches(Lnet/minecraft/class_1799;Ljava/lang/String;)Z\"]\n"
                + "    }\n"
                + "  ]\n"
                + "}\n";

        JechTargetMerger.MergeStats stats = JechTargetMerger.mergeCompatJson(
                targets, "my_mod", "META-INF/jecharacters.json", multiMappingJson, fabricIntermediary, null, null);
        assertEquals(1, stats.methodTargetsAdded);

        JsonArray additional = targets.getAsJsonObject("contains").getAsJsonArray("additional");
        assertEquals(1, additional.size());
        assertEquals("com.example.ItemFilter:matches(Lnet/minecraft/class_1799;Ljava/lang/String;)Z", additional.get(0).getAsString());
    }

    @Test
    void handlesMalformedJsonGracefullyAndLoadsExtraConfig(@TempDir Path tempDir) throws Exception {
        JsonObject targets = baseTargets("net/minecraft/client/searchtree/SuffixArray");
        List<String> warnings = new ArrayList<>();
        JechTargetMerger.MergeStats badStats = JechTargetMerger.mergeCompatJson(
                targets, "broken_mod", "META-INF/jecharacters.json", "{ broken json", null, null, warnings::add);
        assertEquals(0, badStats.totalApplied());
        assertEquals(1, warnings.size());

        // First call creates template
        JechTargetMerger.loadOrCreateExtraConfig(targets, tempDir, null, warnings::add);
        Path extra = tempDir.resolve(JechTargetMerger.EXTRA_CONFIG_FILE);
        assertTrue(Files.isRegularFile(extra));
        String templateText = Files.readString(extra, StandardCharsets.UTF_8);
        assertTrue(templateText.contains("\"startsWith\""));
        assertTrue(templateText.contains("\"lucene\""));

        // Second call merges user entries cleanly
        Files.writeString(extra, "{\n"
                + "  \"contains\": { \"additional\": [\"com.user.Extra:search(Ljava/lang/String;)Z\"] },\n"
                + "  \"removals\": [\"com.legacy.mod.OldScreen:match(Ljava/lang/String;)Z\"]\n"
                + "}\n", StandardCharsets.UTF_8);
        JechTargetMerger.loadOrCreateExtraConfig(targets, tempDir, null, warnings::add);

        Set<String> extraContains = new HashSet<>();
        targets.getAsJsonObject("contains").getAsJsonArray("additional").forEach(e -> extraContains.add(e.getAsString()));
        assertTrue(extraContains.contains("com.user.Extra:search(Ljava/lang/String;)Z"));
    }
}
