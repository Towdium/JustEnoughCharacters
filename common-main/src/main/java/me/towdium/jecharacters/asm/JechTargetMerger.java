package me.towdium.jecharacters.asm;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Java 8 / Gson 2.8 compatible data-driven JECH compatibility target merger.
 * <p>Supports mod-supplied {@code META-INF/jecharacters.json}, {@code META-INF/jecharacters/**&#47;*.json},
 * loader custom metadata declarations, and user {@code config/jecharacters-extra.json}.
 */
public final class JechTargetMerger {

    public static final String STANDARD_FILE = "META-INF/jecharacters.json";
    public static final String STANDARD_DIR = "META-INF/jecharacters";
    public static final String EXTRA_CONFIG_FILE = "jecharacters-extra.json";
    public static final String METADATA_KEY = "jecharacters";

    private static final String[] METHOD_SECTIONS = {
            "contains", "equals", "suffix", "regExp", "startsWith"
    };

    private JechTargetMerger() {
    }

    public static String detectMapping(JsonObject targets) {
        if (targets != null && targets.has("suffixClassName") && targets.get("suffixClassName").isJsonPrimitive()) {
            String suffix = targets.get("suffixClassName").getAsString();
            if (suffix.contains("class_")) {
                return "intermediary";
            }
        }
        return "mojang";
    }

    public static MergeStats mergeCompatJson(
            JsonObject targets,
            String modId,
            String sourceLabel,
            String rawJson,
            CompatContext ctx,
            Consumer<String> infoLog,
            Consumer<String> warnLog
    ) {
        if (rawJson == null || rawJson.trim().isEmpty()) {
            return MergeStats.EMPTY;
        }
        String clean = rawJson.charAt(0) == '\uFEFF' ? rawJson.substring(1) : rawJson;
        JsonElement parsed;
        try {
            parsed = new JsonParser().parse(clean);
        } catch (Exception e) {
            warn(warnLog, "[JechCompat] Failed to parse " + sourceLabel + " from mod '" + modId + "': " + e.getMessage());
            return MergeStats.EMPTY;
        }
        if (parsed == null || !parsed.isJsonObject()) {
            warn(warnLog, "[JechCompat] Expected JSON object in " + sourceLabel + " from mod '" + modId + "'");
            return MergeStats.EMPTY;
        }
        return mergeCompatObject(targets, modId, sourceLabel, parsed.getAsJsonObject(), ctx, infoLog, warnLog);
    }

    public static MergeStats mergeCompatObject(
            JsonObject targets,
            String modId,
            String sourceLabel,
            JsonObject root,
            CompatContext ctx,
            Consumer<String> infoLog,
            Consumer<String> warnLog
    ) {
        if (targets == null || root == null) {
            return MergeStats.EMPTY;
        }
        if (!matchesConditions(root, ctx)) {
            return MergeStats.EMPTY;
        }

        MergeStats stats = new MergeStats();
        mergeSingleBlock(targets, modId, sourceLabel, root, stats, infoLog, warnLog);

        if (root.has("entries") && root.get("entries").isJsonArray()) {
            int idx = 0;
            for (JsonElement el : root.getAsJsonArray("entries")) {
                if (el.isJsonObject()) {
                    JsonObject entryObj = el.getAsJsonObject();
                    if (matchesConditions(entryObj, ctx)) {
                        mergeSingleBlock(targets, modId, sourceLabel + "#entries[" + idx + "]", entryObj, stats, infoLog, warnLog);
                    }
                }
                idx++;
            }
        }

        if (stats.totalApplied() > 0) {
            info(infoLog, "[JechCompat] Loaded " + sourceLabel + " (mod '" + modId + "'): +"
                    + stats.methodTargetsAdded + " method targets, +"
                    + stats.luceneRulesAdded + " lucene rules, +"
                    + stats.removalsAdded + " removals"
                    + (stats.skippedEntries > 0 ? " (" + stats.skippedEntries + " invalid skipped)" : ""));
        }
        return stats;
    }

    public static void loadOrCreateExtraConfig(
            JsonObject targets,
            Path configDir,
            Consumer<String> infoLog,
            Consumer<String> warnLog
    ) {
        if (targets == null || configDir == null) {
            return;
        }
        Path extraFile = configDir.resolve(EXTRA_CONFIG_FILE);
        if (!Files.exists(extraFile)) {
            JsonObject template = new JsonObject();
            template.add("removals", new JsonArray());
            for (String section : METHOD_SECTIONS) {
                template.add(section, emptyAdditionalBlock());
            }
            template.add("lucene", emptyAdditionalBlock());
            Gson gson = new GsonBuilder().setPrettyPrinting().create();
            try {
                if (extraFile.getParent() != null) {
                    Files.createDirectories(extraFile.getParent());
                }
                Files.write(extraFile, gson.toJson(template).getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                warn(warnLog, "[JechCompat] Could not create " + extraFile + ": " + e.getMessage());
            }
            return;
        }

        try {
            String raw = new String(Files.readAllBytes(extraFile), StandardCharsets.UTF_8);
            if (raw.trim().isEmpty()) {
                return;
            }
            String clean = raw.charAt(0) == '\uFEFF' ? raw.substring(1) : raw;
            JsonElement parsed = new JsonParser().parse(clean);
            if (parsed == null || !parsed.isJsonObject()) {
                warn(warnLog, "[JechCompat] Ignoring non-object " + extraFile);
                return;
            }
            MergeStats stats = new MergeStats();
            mergeSingleBlock(targets, "user-extra", EXTRA_CONFIG_FILE, parsed.getAsJsonObject(), stats, infoLog, warnLog);
            if (stats.totalApplied() > 0) {
                info(infoLog, "[JechCompat] Loaded " + EXTRA_CONFIG_FILE + ": +"
                        + stats.methodTargetsAdded + " method targets, +"
                        + stats.luceneRulesAdded + " lucene rules, +"
                        + stats.removalsAdded + " removals");
            }
        } catch (Exception e) {
            warn(warnLog, "[JechCompat] Failed to read " + extraFile + ": " + e.getMessage());
        }
    }

    private static void mergeSingleBlock(
            JsonObject targets,
            String modId,
            String sourceLabel,
            JsonObject block,
            MergeStats stats,
            Consumer<String> infoLog,
            Consumer<String> warnLog
    ) {
        for (Map.Entry<String, JsonElement> entry : block.entrySet()) {
            String canonical = canonicalSectionName(entry.getKey());
            if (canonical == null) {
                continue;
            }
            JsonElement value = entry.getValue();
            if ("removals".equals(canonical)) {
                mergeRemovals(targets, modId, sourceLabel, value, stats, infoLog, warnLog);
            } else if ("lucene".equals(canonical)) {
                mergeLucene(targets, modId, sourceLabel, value, stats, warnLog);
            } else {
                mergeMethodSection(targets, canonical, modId, sourceLabel, value, stats, warnLog);
            }
        }
    }

    private static void mergeMethodSection(
            JsonObject targets,
            String sectionName,
            String modId,
            String sourceLabel,
            JsonElement rawValue,
            MergeStats stats,
            Consumer<String> warnLog
    ) {
        JsonArray entries = extractArrayEntries(rawValue);
        if (entries == null || entries.size() == 0) {
            return;
        }
        JsonObject targetSection = ensureSection(targets, sectionName);
        JsonArray additional = targetSection.getAsJsonArray("additional");
        Set<String> existing = collectStringSet(targetSection.getAsJsonArray("default"), additional);

        for (JsonElement el : entries) {
            if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isString()) {
                stats.skippedEntries++;
                warn(warnLog, "[JechCompat] Skipping non-string target in " + sectionName + " (" + sourceLabel + ", mod '" + modId + "')");
                continue;
            }
            String spec = el.getAsString().trim();
            if (!isValidMethodTarget(spec)) {
                stats.skippedEntries++;
                warn(warnLog, "[JechCompat] Skipping malformed method target '" + spec + "' in " + sectionName + " (" + sourceLabel + ", mod '" + modId + "')");
                continue;
            }
            if (existing.add(spec)) {
                additional.add(spec);
                stats.methodTargetsAdded++;
            }
        }
    }

    private static void mergeLucene(
            JsonObject targets,
            String modId,
            String sourceLabel,
            JsonElement rawValue,
            MergeStats stats,
            Consumer<String> warnLog
    ) {
        JsonArray entries = extractArrayEntries(rawValue);
        if (entries == null || entries.size() == 0) {
            return;
        }
        JsonObject targetSection = ensureSection(targets, "lucene");
        JsonArray additional = targetSection.getAsJsonArray("additional");
        Set<String> existingIds = new HashSet<String>();
        collectLuceneIds(targetSection.getAsJsonArray("default"), existingIds);
        collectLuceneIds(additional, existingIds);

        for (JsonElement el : entries) {
            if (!el.isJsonObject()) {
                stats.skippedEntries++;
                warn(warnLog, "[JechCompat] Skipping non-object lucene rule in " + sourceLabel + " (mod '" + modId + "')");
                continue;
            }
            JsonObject ruleObj = el.getAsJsonObject();
            if (!isValidLuceneRule(ruleObj)) {
                stats.skippedEntries++;
                warn(warnLog, "[JechCompat] Skipping invalid lucene rule (missing valid analyzers/queries) in " + sourceLabel + " (mod '" + modId + "')");
                continue;
            }
            String id = ruleObj.has("id") && ruleObj.get("id").isJsonPrimitive()
                    ? ruleObj.get("id").getAsString().trim()
                    : "";
            if (!id.isEmpty() && !existingIds.add(id)) {
                continue;
            }
            additional.add(new JsonParser().parse(ruleObj.toString()));
            stats.luceneRulesAdded++;
        }
    }

    private static void mergeRemovals(
            JsonObject targets,
            String modId,
            String sourceLabel,
            JsonElement rawValue,
            MergeStats stats,
            Consumer<String> infoLog,
            Consumer<String> warnLog
    ) {
        JsonArray entries = extractArrayEntries(rawValue);
        if (entries == null || entries.size() == 0) {
            return;
        }
        JsonArray removals = ensureRemovals(targets);
        Set<String> existing = collectStringSet(removals, null);
        for (JsonElement el : entries) {
            if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isString()) {
                stats.skippedEntries++;
                warn(warnLog, "[JechCompat] Skipping non-string removal entry in " + sourceLabel + " (mod '" + modId + "')");
                continue;
            }
            String target = el.getAsString().trim();
            if (target.isEmpty()) {
                continue;
            }
            if (existing.add(target)) {
                removals.add(target);
                stats.removalsAdded++;
                if (!"user-extra".equals(modId)) {
                    info(infoLog, "[JechCompat] Mod '" + modId + "' (" + sourceLabel + ") requested removal of target: " + target);
                }
            }
        }
    }

    private static boolean matchesConditions(JsonObject obj, CompatContext ctx) {
        if (ctx == null || !obj.has("conditions") || !obj.get("conditions").isJsonObject()) {
            return true;
        }
        JsonObject cond = obj.getAsJsonObject("conditions");

        if (cond.has("loaders") && cond.get("loaders").isJsonArray()) {
            boolean matched = false;
            for (JsonElement el : cond.getAsJsonArray("loaders")) {
                if (el.isJsonPrimitive() && ctx.loader.equalsIgnoreCase(el.getAsString().trim())) {
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                return false;
            }
        }

        if (cond.has("mappings") && cond.get("mappings").isJsonArray()) {
            boolean matched = false;
            String[] activeMappings = ctx.mapping.split(",");
            for (JsonElement el : cond.getAsJsonArray("mappings")) {
                if (el.isJsonPrimitive()) {
                    String expected = el.getAsString().trim();
                    for (String actual : activeMappings) {
                        if (actual.trim().equalsIgnoreCase(expected)) {
                            matched = true;
                            break;
                        }
                    }
                    if (matched) break;
                }
            }
            if (!matched) {
                return false;
            }
        }

        if (cond.has("modsLoaded") && cond.get("modsLoaded").isJsonArray()) {
            for (JsonElement el : cond.getAsJsonArray("modsLoaded")) {
                if (el.isJsonPrimitive()) {
                    String req = el.getAsString().trim();
                    if (!req.isEmpty() && !ctx.loadedMods.contains(req)) {
                        return false;
                    }
                }
            }
        }

        if (cond.has("modsAbsent") && cond.get("modsAbsent").isJsonArray()) {
            for (JsonElement el : cond.getAsJsonArray("modsAbsent")) {
                if (el.isJsonPrimitive()) {
                    String forbidden = el.getAsString().trim();
                    if (!forbidden.isEmpty() && ctx.loadedMods.contains(forbidden)) {
                        return false;
                    }
                }
            }
        }

        if (cond.has("classesPresent") && cond.get("classesPresent").isJsonArray() && ctx.classExists != null) {
            for (JsonElement el : cond.getAsJsonArray("classesPresent")) {
                if (el.isJsonPrimitive()) {
                    String cls = el.getAsString().trim();
                    if (!cls.isEmpty() && !ctx.classExists.test(cls)) {
                        return false;
                    }
                }
            }
        }

        return true;
    }

    public static boolean isValidMethodTarget(String spec) {
        if (spec == null || spec.isEmpty()) {
            return false;
        }
        int colon = spec.indexOf(':');
        if (colon <= 0 || colon >= spec.length() - 1) {
            return false;
        }
        int openParen = spec.indexOf('(', colon + 1);
        int closeParen = spec.indexOf(')', openParen + 1);
        return openParen > colon + 1 && closeParen > openParen && closeParen < spec.length() - 1;
    }

    private static boolean isValidLuceneRule(JsonObject rule) {
        boolean hasAny = false;
        if (rule.has("analyzers") && rule.get("analyzers").isJsonArray()) {
            for (JsonElement e : rule.getAsJsonArray("analyzers")) {
                if (!e.isJsonObject()) return false;
                JsonObject a = e.getAsJsonObject();
                if (!a.has("target") || !a.get("target").isJsonPrimitive() || !isValidMethodTarget(a.get("target").getAsString())) {
                    return false;
                }
                hasAny = true;
            }
        }
        if (rule.has("queries") && rule.get("queries").isJsonArray()) {
            for (JsonElement e : rule.getAsJsonArray("queries")) {
                if (!e.isJsonObject()) return false;
                JsonObject q = e.getAsJsonObject();
                if (!q.has("target") || !q.get("target").isJsonPrimitive() || !isValidMethodTarget(q.get("target").getAsString())) {
                    return false;
                }
                hasAny = true;
            }
        }
        return hasAny;
    }

    private static JsonArray extractArrayEntries(JsonElement raw) {
        if (raw == null || raw.isJsonNull()) {
            return null;
        }
        if (raw.isJsonArray()) {
            return raw.getAsJsonArray();
        }
        if (raw.isJsonObject()) {
            JsonObject obj = raw.getAsJsonObject();
            JsonArray combined = new JsonArray();
            if (obj.has("default") && obj.get("default").isJsonArray()) {
                for (JsonElement e : obj.getAsJsonArray("default")) {
                    combined.add(e);
                }
            }
            if (obj.has("additional") && obj.get("additional").isJsonArray()) {
                for (JsonElement e : obj.getAsJsonArray("additional")) {
                    combined.add(e);
                }
            }
            return combined;
        }
        return null;
    }

    private static String canonicalSectionName(String rawKey) {
        if (rawKey == null) {
            return null;
        }
        String lower = rawKey.trim().toLowerCase(Locale.ROOT);
        switch (lower) {
            case "contains": return "contains";
            case "equals": return "equals";
            case "suffix": return "suffix";
            case "regexp":
            case "regex": return "regExp";
            case "startswith": return "startsWith";
            case "lucene":
            case "shadowlucene": return "lucene";
            case "removals": return "removals";
            default: return null;
        }
    }

    private static JsonObject ensureSection(JsonObject targets, String sectionName) {
        if (!targets.has(sectionName) || !targets.get(sectionName).isJsonObject()) {
            JsonObject section = new JsonObject();
            section.add("default", new JsonArray());
            section.add("additional", new JsonArray());
            targets.add(sectionName, section);
            return section;
        }
        JsonObject section = targets.getAsJsonObject(sectionName);
        if (!section.has("default") || !section.get("default").isJsonArray()) {
            section.add("default", new JsonArray());
        }
        if (!section.has("additional") || !section.get("additional").isJsonArray()) {
            section.add("additional", new JsonArray());
        }
        return section;
    }

    private static JsonArray ensureRemovals(JsonObject targets) {
        if (!targets.has("removals") || !targets.get("removals").isJsonArray()) {
            JsonArray arr = new JsonArray();
            targets.add("removals", arr);
            return arr;
        }
        return targets.getAsJsonArray("removals");
    }

    private static Set<String> collectStringSet(JsonArray a, JsonArray b) {
        Set<String> set = new HashSet<String>();
        if (a != null) {
            for (JsonElement el : a) {
                if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
                    set.add(el.getAsString());
                }
            }
        }
        if (b != null) {
            for (JsonElement el : b) {
                if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
                    set.add(el.getAsString());
                }
            }
        }
        return set;
    }

    private static void collectLuceneIds(JsonArray arr, Set<String> out) {
        if (arr == null) return;
        for (JsonElement el : arr) {
            if (el.isJsonObject()) {
                JsonObject o = el.getAsJsonObject();
                if (o.has("id") && o.get("id").isJsonPrimitive()) {
                    String id = o.get("id").getAsString().trim();
                    if (!id.isEmpty()) {
                        out.add(id);
                    }
                }
            }
        }
    }

    private static JsonObject emptyAdditionalBlock() {
        JsonObject template = new JsonObject();
        template.add("additional", new JsonArray());
        return template;
    }

    private static void info(Consumer<String> log, String msg) {
        if (log != null) log.accept(msg);
    }

    private static void warn(Consumer<String> log, String msg) {
        if (log != null) log.accept(msg);
    }

    public static final class CompatContext {
        public final String loader;
        public final String mapping;
        public final Set<String> loadedMods;
        public final Predicate<String> classExists;

        public CompatContext(String loader, String mapping, Set<String> loadedMods, Predicate<String> classExists) {
            this.loader = loader != null ? loader : "";
            this.mapping = mapping != null ? mapping : "mojang";
            this.loadedMods = loadedMods != null ? Collections.unmodifiableSet(new HashSet<String>(loadedMods)) : Collections.<String>emptySet();
            this.classExists = classExists;
        }
    }

    public static final class MergeStats {
        public static final MergeStats EMPTY = new MergeStats();
        public int methodTargetsAdded;
        public int luceneRulesAdded;
        public int removalsAdded;
        public int skippedEntries;

        public int totalApplied() {
            return methodTargetsAdded + luceneRulesAdded + removalsAdded;
        }
    }
}
