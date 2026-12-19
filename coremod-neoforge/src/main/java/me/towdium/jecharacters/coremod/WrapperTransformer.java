package me.towdium.jecharacters.coremod;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import cpw.mods.modlauncher.api.ITransformer;
import cpw.mods.modlauncher.api.ITransformerVotingContext;
import cpw.mods.modlauncher.api.TargetType;
import cpw.mods.modlauncher.api.TransformerVoteResult;
import me.towdium.jecharacters.asm.JechClassTransformer;
import me.towdium.jecharacters.asm.JechTargetMerger;
import me.towdium.jecharacters.asm.Transformer;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.fml.loading.moddiscovery.ModFileInfo;
import net.neoforged.neoforgespi.language.IModInfo;
import net.neoforged.neoforgespi.locating.IModFile;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.tree.ClassNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.ServiceLoader;
import java.util.ServiceLoader.Provider;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class WrapperTransformer implements ITransformer<ClassNode> {

    private final static Logger log = LogManager.getLogger("JechTransformer");

    private final JechClassTransformer delegate;

    public WrapperTransformer() {
        InputStream is = JechClassTransformer.class.getClassLoader().getResourceAsStream("me/towdium/jecharacters/targets.json");
        if (is == null) {
            throw new RuntimeException("Could not find targets.json. JechTransformer will not be loaded.");
        }
        JsonObject targets = JsonParser.parseReader(new InputStreamReader(is, StandardCharsets.UTF_8)).getAsJsonObject();
        ModuleLayer layer = WrapperTransformer.class.getModule().getLayer();
        var transformers = ServiceLoader.load(layer, Transformer.class).stream().map(Provider::get).toList();

        // 1. Discover and merge mod-supplied data-driven compat JSONs
        loadModCompatTargets(targets);

        // 2. Load/create user config/jecharacters-extra.json (highest priority)
        JechTargetMerger.loadOrCreateExtraConfig(
                targets,
                FMLPaths.CONFIGDIR.get(),
                log::info,
                log::warn
        );

        delegate = new JechClassTransformer(transformers, targets);
    }

    private static void loadModCompatTargets(JsonObject targets) {
        LoadingModList modList = LoadingModList.get();
        if (modList == null) {
            return;
        }
        List<ModFileInfo> modFiles = new ArrayList<>(modList.getModFiles());
        modFiles.sort(Comparator.comparing(mf -> mf.getFile().getFileName()));

        Set<String> loadedModIds = new HashSet<>();
        for (IModInfo modInfo : modList.getMods()) {
            loadedModIds.add(modInfo.getModId());
        }

        JechTargetMerger.CompatContext ctx = new JechTargetMerger.CompatContext(
                "neoforge",
                "mojang",
                loadedModIds,
                cls -> {
                    String[] segments = (cls.replace('.', '/') + ".class").split("/");
                    for (ModFileInfo mf : modFiles) {
                        Path p = mf.getFile().findResource(segments);
                        if (p != null && Files.isRegularFile(p)) {
                            return true;
                        }
                    }
                    return false;
                }
        );

        for (ModFileInfo modFileInfo : modFiles) {
            IModFile modFile = modFileInfo.getFile();
            String primaryModId = modFileInfo.getMods().isEmpty()
                    ? modFile.getFileName()
                    : modFileInfo.getMods().get(0).getModId();
            if ("jecharacters".equals(primaryModId) || "minecraft".equals(primaryModId) || "neoforge".equals(primaryModId)) {
                continue;
            }
            Set<String> seenPaths = new HashSet<>();

            // Standard single file: META-INF/jecharacters.json
            loadFromModFile(modFile, primaryModId, JechTargetMerger.STANDARD_FILE, seenPaths, targets, ctx);

            // Standard directory: META-INF/jecharacters/**/*.json
            Path dir = modFile.findResource("META-INF", "jecharacters");
            if (dir != null && Files.isDirectory(dir)) {
                try (Stream<Path> walk = Files.walk(dir)) {
                    List<Path> jsonFiles = new ArrayList<>();
                    walk.filter(Files::isRegularFile)
                            .filter(p -> p.getFileName().toString().endsWith(".json"))
                            .forEach(jsonFiles::add);
                    jsonFiles.sort(Comparator.comparing(p -> dir.relativize(p).toString()));
                    for (Path file : jsonFiles) {
                        String rel = JechTargetMerger.STANDARD_DIR + "/" + dir.relativize(file).toString().replace('\\', '/');
                        if (seenPaths.add(rel)) {
                            mergeFile(file, primaryModId, rel, targets, ctx);
                        }
                    }
                } catch (IOException e) {
                    log.warn("[JechCompat] Failed scanning {} in mod '{}': {}", JechTargetMerger.STANDARD_DIR, primaryModId, e.getMessage());
                }
            }

            // Optional neoforge.mods.toml modProperties.jecharacters declaration
            for (IModInfo modInfo : modFileInfo.getMods()) {
                Object prop = modInfo.getModProperties().get(JechTargetMerger.METADATA_KEY);
                if (prop instanceof String s) {
                    loadFromModFile(modFile, modInfo.getModId(), normalizeResourcePath(s), seenPaths, targets, ctx);
                } else if (prop instanceof Collection<?> col) {
                    for (Object item : col) {
                        if (item instanceof String s) {
                            loadFromModFile(modFile, modInfo.getModId(), normalizeResourcePath(s), seenPaths, targets, ctx);
                        }
                    }
                }
            }
        }
    }

    private static void loadFromModFile(
            IModFile modFile,
            String modId,
            String resourcePath,
            Set<String> seenPaths,
            JsonObject targets,
            JechTargetMerger.CompatContext ctx
    ) {
        if (resourcePath.isEmpty() || !seenPaths.add(resourcePath)) {
            return;
        }
        Path found = modFile.findResource(resourcePath.split("/"));
        if (found != null && Files.isRegularFile(found)) {
            mergeFile(found, modId, resourcePath, targets, ctx);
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
            String raw = Files.readString(file, StandardCharsets.UTF_8);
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

    @Override
    public @NotNull ClassNode transform(ClassNode input, ITransformerVotingContext context) {
        delegate.transform(input);
        return input;
    }

    @Override
    public @NotNull TransformerVoteResult castVote(ITransformerVotingContext context) {
        return TransformerVoteResult.YES;
    }

    @Override
    public @NotNull Set<Target<ClassNode>> targets() {
        return delegate.getTransformers()
                .stream()
                .flatMap(transformer -> transformer.targetClasses().stream().map(Target::targetClass))
                .collect(Collectors.toSet());
    }

    @Override
    public @NotNull TargetType<ClassNode> getTargetType() {
        return TargetType.CLASS;
    }
}
