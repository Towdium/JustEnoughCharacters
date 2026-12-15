package dev.vfyjxf.gradle;

import com.google.gson.*;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.logging.Logger;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.*;
import org.yaml.snakeyaml.Yaml;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.*;
import java.util.stream.Collectors;

public abstract class GenerateTargetConfigTask extends DefaultTask {

    private static final String FLUID_STACK = "Lnet/minecraftforge/fluids/FluidStack";
    private static final Set<String> STRUCTURED_SECTIONS = Set.of("lucene", "shadowLucene");

    @InputFile
    public abstract RegularFileProperty getMappingsFile();

    @InputFiles
    public abstract ConfigurableFileCollection getTargetConfig();

    @Input
    public abstract Property<String> getSuffixClassName();

    @OutputFile
    public abstract RegularFileProperty getConfigFile();

    @TaskAction
    public void generateConfig() {
        Set<File> configFiles = getTargetConfig().getFiles();
        File mappingFile = getMappingsFile().get().getAsFile();
        Yaml yaml = new Yaml();
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        Map<String, Set<String>> allTypedTargets = new LinkedHashMap<>();
        Map<String, List<JsonObject>> structuredSections = new LinkedHashMap<>();

        try {
            Map<String, List<Map<String, String>>> mappings = mappingFile.exists() && mappingFile.isFile() ?
                    yaml.load(Files.readString(mappingFile.toPath())) : new HashMap<>();
            var project = getProject();
            Path targetsJsonPath = getConfigFile().getAsFile().get().toPath();
            boolean fabric = project.getName().contains("fabric");
            // Forge 1.16.5 ships in the MCP namespace, other versions keep Mojang class names.
            boolean mcp = !fabric && project.getPath().contains("1.16.5");

            for (File file : configFiles) {
                if (file == null || !file.isFile()) continue;
                if (!getFileExtension(file.getName()).equals("yaml")) continue;

                Map<String, Object> rawConfig = yaml.load(Files.readString(file.toPath()));
                if (rawConfig == null) continue;

                for (var entry : rawConfig.entrySet()) {
                    String type = entry.getKey();
                    Object value = entry.getValue();
                    if (!(value instanceof List<?> rawList)) continue;

                    if (STRUCTURED_SECTIONS.contains(type)) {
                        List<JsonObject> sectionList = structuredSections.computeIfAbsent(type, k -> new ArrayList<>());
                        for (Object item : rawList) {
                            if (item instanceof Map<?, ?>) {
                                JsonObject obj = gson.toJsonTree(item).getAsJsonObject();
                                if (fabric) {
                                    remapJsonStrings(obj, mappings, "intermediary");
                                } else if (mcp) {
                                    remapJsonStrings(obj, mappings, "mcp");
                                }
                                sectionList.add(obj);
                            }
                        }
                    } else {
                        List<String> targets = rawList.stream()
                                .filter(String.class::isInstance)
                                .map(String.class::cast)
                                .filter(this::checkTargetFormat)
                                .distinct()
                                .toList();
                        allTypedTargets.computeIfAbsent(type, k -> new TreeSet<>()).addAll(targets);
                    }
                }
            }

            JsonObject targetsJson = new JsonObject();

            for (var entry : allTypedTargets.entrySet()) {
                var type = entry.getKey();
                var targets = entry.getValue();
                var typedTargetArray = new JsonArray();
                if (fabric) {
                    targets = targets.stream()
                            .filter(GenerateTargetConfigTask::notContainsFluidStack)
                            .map(mapped -> remap(mapped, mappings, "intermediary"))
                            .collect(Collectors.toSet());
                } else if (mcp) {
                    targets = targets.stream()
                            .map(mapped -> remap(mapped, mappings, "mcp"))
                            .collect(Collectors.toSet());
                }
                targets.forEach(typedTargetArray::add);
                var typedJson = new JsonObject();
                typedJson.add("default", typedTargetArray);
                typedJson.add("additional", new JsonArray());
                targetsJson.add(type, typedJson);
            }

            for (var entry : structuredSections.entrySet()) {
                JsonArray defaultArray = new JsonArray();
                Map<String, JsonObject> byId = new LinkedHashMap<>();
                List<JsonObject> anonymous = new ArrayList<>();
                for (JsonObject obj : entry.getValue()) {
                    String id = obj.has("id") && obj.get("id").isJsonPrimitive() ? obj.get("id").getAsString() : "";
                    if (!id.isEmpty()) {
                        byId.put(id, obj);
                    } else {
                        anonymous.add(obj);
                    }
                }
                byId.values().forEach(defaultArray::add);
                anonymous.forEach(defaultArray::add);
                JsonObject sectionJson = new JsonObject();
                sectionJson.add("default", defaultArray);
                sectionJson.add("additional", new JsonArray());
                targetsJson.add(entry.getKey(), sectionJson);
            }

            targetsJson.add("removals", new JsonArray());
            targetsJson.add("suffixClassName", new JsonPrimitive(getSuffixClassName().get()));

            String jsonStr = gson.toJson(targetsJson);
            File jsonFile = targetsJsonPath.toFile();
            if (jsonFile.exists() && !jsonFile.delete()) {
                throw new RuntimeException("Failed to delete existing targets.json file: " + jsonFile.getAbsolutePath());
            }
            Files.createDirectories(targetsJsonPath.getParent());
            Files.writeString(targetsJsonPath,
                    jsonStr,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE
            );
            JsonParser.parseString(Files.readString(targetsJsonPath));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static void remapJsonStrings(JsonElement element, Map<String, List<Map<String, String>>> mappings, String namespace) {
        if (element.isJsonObject()) {
            JsonObject obj = element.getAsJsonObject();
            for (String key : new ArrayList<>(obj.keySet())) {
                JsonElement child = obj.get(key);
                if (child.isJsonPrimitive() && child.getAsJsonPrimitive().isString()) {
                    obj.addProperty(key, remap(child.getAsString(), mappings, namespace));
                } else {
                    remapJsonStrings(child, mappings, namespace);
                }
            }
        } else if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            for (int i = 0; i < array.size(); i++) {
                JsonElement child = array.get(i);
                if (child.isJsonPrimitive() && child.getAsJsonPrimitive().isString()) {
                    array.set(i, new JsonPrimitive(remap(child.getAsString(), mappings, namespace)));
                } else {
                    remapJsonStrings(child, mappings, namespace);
                }
            }
        }
    }

    private static String remap(String target, Map<String, List<Map<String, String>>> mappings, String namespace) {
        for (var mappingEntry : mappings.entrySet()) {
            if (target.contains(mappingEntry.getKey())) {
                String mapped = getMapping(namespace, mappingEntry.getValue());
                if (mapped != null) target = target.replace(mappingEntry.getKey(), mapped);
            }
        }
        return target;
    }

    private static String getMapping(String namespace, List<Map<String, String>> list) {
        return list.stream()
                .filter(mapping -> mapping.containsKey(namespace))
                .findFirst()
                .map(mapping -> mapping.get(namespace))
                .orElse(null);
    }

    private static String getFileExtension(String fileName) {
        int dotIndex = fileName.lastIndexOf('.');
        return dotIndex == -1 ? "" : fileName.substring(dotIndex + 1);
    }

    private boolean checkTargetFormat(String target) {
        Logger logger = getProject().getLogger();
        String[] split = target.split(":");
        if (split.length != 2) {
            logger.error("Invalid target: \"{}\", expected format is namespace:name", target);
            return false;
        }
        for (String s : split) {
            if (s.contains(" ")) {
                logger.error("Invalid target: \"{}\", namespace and name must not contain spaces", target);
                return false;
            }
        }
        return true;
    }

    private static boolean notContainsFluidStack(String s) {
        return !s.contains(FLUID_STACK);
    }
}
