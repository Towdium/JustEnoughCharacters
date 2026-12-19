package me.towdium.jecharacters.mixin;

import com.google.common.collect.ImmutableList;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import me.towdium.jecharacters.asm.ITransformer;
import me.towdium.jecharacters.asm.JechClassTransformer;
import me.towdium.jecharacters.asm.JechTargetMerger;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.CustomValue;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.transformers.TreeTransformer;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Based on SpASM
 */
public class JechMixinPlugin implements IMixinConfigPlugin {

    static final ImmutableList<ITransformer> TRANSFORMERS = entrypoint("transformer", ITransformer.class);
    private static final Logger log = LogManager.getLogger("JechTransformer");

    public JechMixinPlugin() {
    }

    static {
        try {
            hook();
        } catch (NoSuchFieldException | IllegalAccessException e) {
            throw new RuntimeException(e);
        }
    }

    private static <ENTRYPOINT> ImmutableList<ENTRYPOINT> entrypoint(final @NotNull String key, final @NotNull Class<ENTRYPOINT> entrypointClass) {
        return ImmutableList.copyOf(FabricLoader.getInstance().getEntrypoints("jech:" + key, entrypointClass));
    }

    @SuppressWarnings("unchecked")
    private static <T extends TreeTransformer & IMixinTransformer> void hook() throws NoSuchFieldException, IllegalAccessException {
        ClassLoader knotClassLoader = JechMixinPlugin.class.getClassLoader();
        Field knotClassDelegateField = knotClassLoader.getClass().getDeclaredField("delegate");
        knotClassDelegateField.setAccessible(true);
        Object knotClassDelegate = knotClassDelegateField.get(knotClassLoader);
        Field mixinTransformerField = knotClassDelegate.getClass().getDeclaredField("mixinTransformer");
        mixinTransformerField.setAccessible(true);
        InputStream is = JechClassTransformer.class.getClassLoader().getResourceAsStream("me/towdium/jecharacters/targets.json");
        if (is == null) {
            throw new RuntimeException("Could not find targets.json. JechTransformer will not be loaded.");
        }
        JsonObject targets = new JsonParser().parse(new InputStreamReader(is, StandardCharsets.UTF_8)).getAsJsonObject();

        // 1. Discover and merge mod-supplied data-driven compat JSONs
        loadModCompatTargets(targets, knotClassLoader);

        // 2. Load/create user config/jecharacters-extra.json (highest priority)
        JechTargetMerger.loadOrCreateExtraConfig(
                targets,
                FabricLoader.getInstance().getConfigDir(),
                log::info,
                log::warn
        );

        mixinTransformerField.set(knotClassDelegate, new MixinTransformerHook<>((T) mixinTransformerField.get(knotClassDelegate), new JechClassTransformer(TRANSFORMERS, targets)));
    }

    private static void loadModCompatTargets(JsonObject targets, ClassLoader classLoader) {
        List<ModContainer> mods = new ArrayList<ModContainer>(FabricLoader.getInstance().getAllMods());
        mods.sort(Comparator.comparing(m -> m.getMetadata().getId()));

        Set<String> loadedModIds = new HashSet<String>();
        for (ModContainer mod : mods) {
            loadedModIds.add(mod.getMetadata().getId());
        }

        JechTargetMerger.CompatContext ctx = new JechTargetMerger.CompatContext(
                "fabric",
                JechTargetMerger.detectMapping(targets),
                loadedModIds,
                cls -> classLoader.getResource(cls.replace('.', '/') + ".class") != null
        );

        for (ModContainer mod : mods) {
            String modId = mod.getMetadata().getId();
            if ("jecharacters".equals(modId) || "minecraft".equals(modId) || "java".equals(modId) || "fabricloader".equals(modId)) {
                continue;
            }
            Set<String> seenPaths = new HashSet<String>();

            // Standard single file: META-INF/jecharacters.json
            loadFromModPath(mod, modId, JechTargetMerger.STANDARD_FILE, seenPaths, targets, ctx);

            // Standard directory: META-INF/jecharacters/**/*.json
            Optional<Path> dirOpt = mod.findPath(JechTargetMerger.STANDARD_DIR);
            if (dirOpt.isPresent() && Files.isDirectory(dirOpt.get())) {
                Path dir = dirOpt.get();
                try (Stream<Path> walk = Files.walk(dir)) {
                    List<Path> jsonFiles = new ArrayList<Path>();
                    walk.filter(Files::isRegularFile)
                            .filter(p -> p.getFileName().toString().endsWith(".json"))
                            .forEach(jsonFiles::add);
                    jsonFiles.sort(Comparator.comparing(p -> dir.relativize(p).toString()));
                    for (Path file : jsonFiles) {
                        String rel = JechTargetMerger.STANDARD_DIR + "/" + dir.relativize(file).toString().replace('\\', '/');
                        if (seenPaths.add(rel)) {
                            mergeFile(file, modId, rel, targets, ctx);
                        }
                    }
                } catch (IOException e) {
                    log.warn("[JechCompat] Failed scanning {} in mod '{}': {}", JechTargetMerger.STANDARD_DIR, modId, e.getMessage());
                }
            }

            // Optional fabric.mod.json custom.jecharacters declaration
            CustomValue custom = mod.getMetadata().getCustomValue(JechTargetMerger.METADATA_KEY);
            if (custom != null) {
                loadFromCustomValue(mod, modId, custom, seenPaths, targets, ctx);
            }
        }
    }

    private static void loadFromCustomValue(
            ModContainer mod,
            String modId,
            CustomValue custom,
            Set<String> seenPaths,
            JsonObject targets,
            JechTargetMerger.CompatContext ctx
    ) {
        switch (custom.getType()) {
            case STRING:
                loadFromModPath(mod, modId, normalizeResourcePath(custom.getAsString()), seenPaths, targets, ctx);
                break;
            case ARRAY:
                for (CustomValue item : custom.getAsArray()) {
                    if (item.getType() == CustomValue.CvType.STRING) {
                        loadFromModPath(mod, modId, normalizeResourcePath(item.getAsString()), seenPaths, targets, ctx);
                    }
                }
                break;
            case OBJECT:
                JsonElement converted = toGson(custom);
                if (converted.isJsonObject()) {
                    JsonObject obj = converted.getAsJsonObject();
                    if (obj.has("files") && obj.get("files").isJsonArray()) {
                        for (JsonElement f : obj.getAsJsonArray("files")) {
                            if (f.isJsonPrimitive() && f.getAsJsonPrimitive().isString()) {
                                loadFromModPath(mod, modId, normalizeResourcePath(f.getAsString()), seenPaths, targets, ctx);
                            }
                        }
                    }
                    JechTargetMerger.mergeCompatObject(targets, modId, "fabric.mod.json#custom.jecharacters", obj, ctx, log::info, log::warn);
                }
                break;
            default:
                break;
        }
    }

    private static void loadFromModPath(
            ModContainer mod,
            String modId,
            String resourcePath,
            Set<String> seenPaths,
            JsonObject targets,
            JechTargetMerger.CompatContext ctx
    ) {
        if (resourcePath.isEmpty() || !seenPaths.add(resourcePath)) {
            return;
        }
        Optional<Path> opt = mod.findPath(resourcePath);
        if (opt.isPresent() && Files.isRegularFile(opt.get())) {
            mergeFile(opt.get(), modId, resourcePath, targets, ctx);
        }
    }

    private static void mergeFile(
            Path file,
            String modId,
            String sourceLabel,
            JsonObject targets,
            JechTargetMerger.CompatContext ctx
    ) {
        try {
            String raw = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            JechTargetMerger.mergeCompatJson(targets, modId, sourceLabel, raw, ctx, log::info, log::warn);
        } catch (IOException e) {
            log.warn("[JechCompat] Failed reading {} from mod '{}': {}", sourceLabel, modId, e.getMessage());
        }
    }

    private static String normalizeResourcePath(String path) {
        if (path == null) return "";
        String clean = path.trim().replace('\\', '/');
        while (clean.startsWith("/")) {
            clean = clean.substring(1);
        }
        return clean;
    }

    private static JsonElement toGson(CustomValue cv) {
        switch (cv.getType()) {
            case OBJECT: {
                JsonObject obj = new JsonObject();
                for (Map.Entry<String, CustomValue> entry : cv.getAsObject()) {
                    obj.add(entry.getKey(), toGson(entry.getValue()));
                }
                return obj;
            }
            case ARRAY: {
                JsonArray arr = new JsonArray();
                for (CustomValue item : cv.getAsArray()) {
                    arr.add(toGson(item));
                }
                return arr;
            }
            case STRING:
                return new JsonPrimitive(cv.getAsString());
            case NUMBER:
                return new JsonPrimitive(cv.getAsNumber());
            case BOOLEAN:
                return new JsonPrimitive(cv.getAsBoolean());
            case NULL:
            default:
                return JsonNull.INSTANCE;
        }
    }

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
