package me.towdium.jecharacters.probe.analyzer;

import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads, maps, validates, and cleanly patches JECh's {@code generate.yaml} and {@code mapping.yaml}
 * while preserving existing formatting and comments.
 */
public final class GenerateYamlHelper {

    public static final List<String> KNOWN_TYPES = List.of("suffix", "contains", "equals", "regExp", "startsWith");

    private GenerateYamlHelper() {
    }

    public static Map<String, List<String>> readGenerateYaml(Path path) throws IOException {
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (String t : KNOWN_TYPES) {
            out.put(t, new ArrayList<>());
        }
        if (path == null || !Files.isRegularFile(path)) {
            return out;
        }
        Yaml yaml = new Yaml();
        Object loaded = yaml.load(Files.readString(path, StandardCharsets.UTF_8));
        if (loaded instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String key = String.valueOf(entry.getKey());
                List<String> list = out.computeIfAbsent(key, k -> new ArrayList<>());
                if (entry.getValue() instanceof List<?> values) {
                    for (Object v : values) {
                        if (v != null) {
                            list.add(String.valueOf(v));
                        }
                    }
                }
            }
        }
        return out;
    }

    public static Map<String, String> readMappingYaml(Path path) throws IOException {
        Map<String, String> out = new LinkedHashMap<>();
        if (path == null || !Files.isRegularFile(path)) {
            return out;
        }
        Yaml yaml = new Yaml();
        Object loaded = yaml.load(Files.readString(path, StandardCharsets.UTF_8));
        if (loaded instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    out.put(String.valueOf(entry.getKey()), String.valueOf(entry.getValue()));
                }
            }
        }
        return out;
    }

    public static String applyFabricMapping(String target, Map<String, String> mappings) {
        String mapped = target;
        for (Map.Entry<String, String> e : mappings.entrySet()) {
            if (mapped.contains(e.getKey())) {
                mapped = mapped.replace(e.getKey(), e.getValue());
            }
        }
        return mapped;
    }

    public static String reverseFabricMapping(String target, Map<String, String> mappings) {
        String unmapped = target;
        for (Map.Entry<String, String> e : mappings.entrySet()) {
            if (unmapped.contains(e.getValue())) {
                unmapped = unmapped.replace(e.getValue(), e.getKey());
            }
        }
        return unmapped;
    }

    public static boolean isValidTargetFormat(String target) {
        if (target == null || target.isBlank()) return false;
        String[] split = target.split(":");
        if (split.length != 2) return false;
        if (split[0].isEmpty() || split[1].isEmpty()) return false;
        if (split[0].contains(" ") || split[1].contains(" ")) return false;
        int parenOpen = split[1].indexOf('(');
        int parenClose = split[1].indexOf(')');
        return parenOpen > 0 && parenClose > parenOpen && parenClose < split[1].length() - 1;
    }

    /**
     * Appends new targets into the corresponding sections of {@code generate.yaml} in place,
     * preserving comments and formatting, then validates the resulting YAML with SnakeYAML.
     *
     * @return list of targets actually inserted (already-present targets are skipped).
     */
    public static List<InsertedTarget> appendTargetsToYaml(
            Path generateYamlPath,
            List<InsertedTarget> additions
    ) throws IOException {
        String content = Files.readString(generateYamlPath, StandardCharsets.UTF_8);
        Map<String, List<String>> existing = readGenerateYaml(generateYamlPath);
        Map<String, Set<String>> existingSetByType = new LinkedHashMap<>();
        existing.forEach((k, v) -> existingSetByType.put(k, new LinkedHashSet<>(v)));

        Map<String, List<InsertedTarget>> grouped = new LinkedHashMap<>();
        List<InsertedTarget> applied = new ArrayList<>();
        for (InsertedTarget item : additions) {
            if (!isValidTargetFormat(item.target())) continue;
            Set<String> existingSet = existingSetByType.computeIfAbsent(item.type(), k -> new LinkedHashSet<>());
            if (existingSet.add(item.target())) {
                grouped.computeIfAbsent(item.type(), k -> new ArrayList<>()).add(item);
                applied.add(item);
            }
        }

        if (applied.isEmpty()) {
            return applied;
        }

        String updated = content;
        for (Map.Entry<String, List<InsertedTarget>> entry : grouped.entrySet()) {
            String type = entry.getKey();
            List<InsertedTarget> items = entry.getValue();
            StringBuilder block = new StringBuilder();
            for (InsertedTarget it : items) {
                String escaped = it.target().replace("\\", "\\\\").replace("\"", "\\\"");
                block.append("  \"").append(escaped).append("\",");
                if (it.comment() != null && !it.comment().isBlank()) {
                    block.append(" # ").append(it.comment().replace('\n', ' ').trim());
                }
                block.append("\n");
            }
            updated = insertIntoYamlArraySection(updated, type, block.toString());
        }

        // Validate syntax before writing
        Yaml yaml = new Yaml();
        Object parsed = yaml.load(updated);
        if (!(parsed instanceof Map<?, ?>)) {
            throw new IllegalStateException("Updated generate.yaml did not parse as a YAML map");
        }

        Files.writeString(generateYamlPath, updated, StandardCharsets.UTF_8);
        return applied;
    }

    static String insertIntoYamlArraySection(String yamlContent, String sectionKey, String linesToInsert) {
        Pattern header = Pattern.compile("(?m)^[\"']?" + Pattern.quote(sectionKey) + "[\"']?\\s*:\\s*\\[\\s*$");
        Matcher m = header.matcher(yamlContent);
        if (!m.find()) {
            String suffix = yamlContent.endsWith("\n") ? "" : "\n";
            return yamlContent + suffix + "\"" + sectionKey + "\": [\n" + linesToInsert + "]\n";
        }
        int searchStart = m.end();
        Pattern closing = Pattern.compile("(?m)^]\\s*$");
        Matcher cm = closing.matcher(yamlContent);
        if (!cm.find(searchStart)) {
            throw new IllegalStateException("Could not find closing ']' for section '" + sectionKey + "' in generate.yaml");
        }
        int insertPos = cm.start();
        String prefix = yamlContent.substring(0, insertPos);
        if (!prefix.endsWith("\n")) {
            linesToInsert = "\n" + linesToInsert;
        }
        return prefix + linesToInsert + yamlContent.substring(insertPos);
    }

    public record InsertedTarget(String type, String target, String comment) {
    }
}
