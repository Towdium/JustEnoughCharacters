package dev.vfyjxf.jechcompat.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import dev.vfyjxf.jechcompat.api.spec.CompatSuiteSpec;
import dev.vfyjxf.jechcompat.api.spec.SceneSpec;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Loads YAML compatibility specs, merges reusable scene presets, expands variables, and validates structure. */
public final class SpecLoader {

    public static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private SpecLoader() {}

    @SuppressWarnings("unchecked")
    public static CompatSuiteSpec load(Path suiteYaml, Path suitesDir, Map<String, String> variables) throws IOException {
        Map<String, Object> raw = readYamlMap(suiteYaml);
        raw = normalizeKeys(raw);
        String mcVersion = raw.get("mcVersion") instanceof String s ? s : "";
        Object sceneObj = raw.get("scene");
        if (sceneObj instanceof Map<?, ?> sceneMap && suitesDir != null) {
            raw.put("scene", resolveScenePreset((Map<String, Object>) sceneMap, suitesDir, mcVersion));
        }
        Object scenariosObj = raw.get("scenarios");
        if (scenariosObj instanceof List<?> scenariosList && suitesDir != null) {
            for (Object item : scenariosList) {
                if (item instanceof Map<?, ?> scMap) {
                    Object scSceneObj = scMap.get("scene");
                    if (scSceneObj instanceof Map<?, ?> scSceneMap) {
                        ((Map<String, Object>) scMap).put(
                                "scene", resolveScenePreset((Map<String, Object>) scSceneMap, suitesDir, mcVersion));
                    }
                }
            }
        }
        CompatSuiteSpec spec = mapToSpec(raw, CompatSuiteSpec.class);
        if (spec.id == null || spec.id.isBlank()) {
            throw new IllegalArgumentException("Suite spec missing required field 'id': " + suiteYaml);
        }
        if (spec.environment == null) {
            spec.environment = new CompatSuiteSpec.EnvironmentSpec();
        }
        if (spec.scene == null) {
            spec.scene = new SceneSpec();
        }
        if (spec.audit == null) {
            spec.audit = new CompatSuiteSpec.AuditSpec();
        }
        expandVariables(spec, variables);
        validate(spec, suiteYaml);
        return spec;
    }

    /**
     * Filters spec.scenarios in place according to a comma-separated selector.
     * Supports exact scenario name (e.g. "ae2_guideme_pinyin_search") or "suiteId:scenarioName".
     * Returns true if at least one scenario matched (or if filter is null/blank).
     */
    public static boolean filterScenarios(CompatSuiteSpec spec, String scenarioFilter) {
        if (scenarioFilter == null || scenarioFilter.isBlank()) {
            return true;
        }
        List<String> tokens = new ArrayList<>();
        for (String raw : scenarioFilter.split(",")) {
            String t = raw.trim();
            if (!t.isEmpty()) tokens.add(t);
        }
        if (tokens.isEmpty()) {
            return true;
        }
        List<CompatSuiteSpec.ScenarioSpec> matched = new ArrayList<>();
        for (CompatSuiteSpec.ScenarioSpec sc : spec.scenarios) {
            for (String tok : tokens) {
                if (tok.contains(":")) {
                    String[] parts = tok.split(":", 2);
                    if (parts[0].trim().equals(spec.id) && parts[1].trim().equals(sc.name)) {
                        matched.add(sc);
                        break;
                    }
                } else if (tok.equals(sc.name)) {
                    matched.add(sc);
                    break;
                }
            }
        }
        spec.scenarios = matched;
        return !matched.isEmpty();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> resolveScenePreset(
            Map<String, Object> sceneMap,
            Path suitesDir,
            String mcVersion
    ) throws IOException {
        Object presetVal = sceneMap.get("preset");
        if (presetVal instanceof String presetName && !presetName.isBlank()) {
            Path presetFile = null;
            if (mcVersion != null && !mcVersion.isBlank()) {
                Path versioned = suitesDir.resolve(mcVersion).resolve("scenes").resolve(presetName + ".yaml");
                if (Files.isRegularFile(versioned)) {
                    presetFile = versioned;
                }
            }
            if (presetFile == null) {
                presetFile = suitesDir.resolve("scenes").resolve(presetName + ".yaml");
            }
            if (!Files.isRegularFile(presetFile)) {
                throw new IllegalArgumentException("Scene preset not found: " + presetFile);
            }
            Map<String, Object> presetRaw = normalizeKeys(readYamlMap(presetFile));
            return mergeSceneMaps(presetRaw, sceneMap);
        }
        return sceneMap;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mergeSceneMaps(Map<String, Object> base, Map<String, Object> override) {
        Map<String, Object> merged = new LinkedHashMap<>(base);
        for (Map.Entry<String, Object> entry : override.entrySet()) {
            String key = entry.getKey();
            Object ov = entry.getValue();
            if (ov == null) {
                continue;
            }
            Object bv = merged.get(key);
            if ("player".equals(key) && bv instanceof Map<?, ?> basePlayer && ov instanceof Map<?, ?> overridePlayer) {
                merged.put(key, mergeSceneMaps((Map<String, Object>) basePlayer, (Map<String, Object>) overridePlayer));
            } else if (bv instanceof List<?> baseList && ov instanceof List<?> overrideList
                    && ("fills".equals(key) || "blocks".equals(key) || "structures".equals(key)
                    || "containers".equals(key) || "blockDataMerges".equals(key) || "commands".equals(key)
                    || "readyChecks".equals(key) || "giveItems".equals(key))) {
                List<Object> combined = new ArrayList<>(baseList);
                combined.addAll(overrideList);
                merged.put(key, combined);
            } else {
                merged.put(key, ov);
            }
        }
        return merged;
    }

    public static String toJson(CompatSuiteSpec spec) {
        return GSON.toJson(spec);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> readYamlMap(Path path) throws IOException {
        String content = Files.readString(path, StandardCharsets.UTF_8);
        Object parsed = new Yaml().load(content);
        if (!(parsed instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException("YAML root must be a mapping: " + path);
        }
        return (Map<String, Object>) map;
    }

    private static <T> T mapToSpec(Map<String, Object> map, Class<T> type) {
        JsonElement tree = GSON.toJsonTree(map);
        return GSON.fromJson(tree, type);
    }

    /** Converts snake_case YAML keys into camelCase fields recursively so specs stay idiomatic YAML. */
    @SuppressWarnings("unchecked")
    private static Object normalizeValue(Object value) {
        if (value instanceof Map<?, ?> map) {
            return normalizeKeys((Map<String, Object>) map);
        }
        if (value instanceof List<?> list) {
            List<Object> out = new ArrayList<>(list.size());
            for (Object item : list) {
                out.add(normalizeValue(item));
            }
            return out;
        }
        return value;
    }

    private static Map<String, Object> normalizeKeys(Map<String, Object> input) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : input.entrySet()) {
            String key = toCamelCase(entry.getKey());
            Object val = entry.getValue();
            if (("jechConfig".equals(key) || "files".equals(key)) && val instanceof Map<?, ?> rawCfg) {
                Map<String, Object> preserved = new LinkedHashMap<>();
                for (Map.Entry<?, ?> e : rawCfg.entrySet()) {
                    preserved.put(String.valueOf(e.getKey()), e.getValue());
                }
                out.put(key, preserved);
            } else {
                out.put(key, normalizeValue(val));
            }
        }
        return out;
    }

    private static String toCamelCase(String key) {
        if (key == null || !key.contains("_")) {
            return key;
        }
        StringBuilder sb = new StringBuilder();
        boolean upper = false;
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (c == '_') {
                upper = true;
            } else if (upper) {
                sb.append(Character.toUpperCase(c));
                upper = false;
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static void expandVariables(CompatSuiteSpec spec, Map<String, String> vars) {
        if (vars == null || vars.isEmpty()) {
            return;
        }
        for (CompatSuiteSpec.ModDependencySpec mod : spec.environment.mods) {
            if (mod.path != null) {
                mod.path = substitute(mod.path, vars);
            }
        }
    }

    private static String substitute(String input, Map<String, String> vars) {
        String out = input;
        for (Map.Entry<String, String> e : vars.entrySet()) {
            out = out.replace("${" + e.getKey() + "}", e.getValue());
        }
        return out;
    }

    private static void validate(CompatSuiteSpec spec, Path source) {
        if (spec.status != null && !spec.status.isBlank() && !"active".equalsIgnoreCase(spec.status)) {
            return;
        }
        if (spec.scenarios == null || spec.scenarios.isEmpty()) {
            throw new IllegalArgumentException("Suite has no scenarios: " + source);
        }
        for (CompatSuiteSpec.ScenarioSpec sc : spec.scenarios) {
            if (sc.name == null || sc.name.isBlank()) {
                throw new IllegalArgumentException("Scenario missing name in " + source);
            }
            if (sc.steps == null || sc.steps.isEmpty()) {
                throw new IllegalArgumentException("Scenario '" + sc.name + "' has no steps in " + source);
            }
            for (var step : sc.steps) {
                if (step.action == null || step.action.isBlank()) {
                    throw new IllegalArgumentException("Step missing action in scenario '" + sc.name + "'");
                }
            }
        }
    }
}
