package me.towdium.jecharacters.coremod;

import com.google.auto.service.AutoService;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.towdium.jecharacters.asm.JechClassTransformer;
import me.towdium.jecharacters.asm.JechTargetMerger;
import me.towdium.jecharacters.asm.Transformer;
import net.neoforged.fml.jarcontents.JarContents;
import net.neoforged.fml.jarcontents.JarResource;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.fml.loading.moddiscovery.ModFileInfo;
import net.neoforged.neoforgespi.language.IModInfo;
import net.neoforged.neoforgespi.locating.IModFile;
import net.neoforged.neoforgespi.transformation.ClassProcessor;
import net.neoforged.neoforgespi.transformation.ProcessorName;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.ServiceLoader.Provider;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

@AutoService(ClassProcessor.class)
public class JechCoreMod implements ClassProcessor {

    private final static Logger log = LogManager.getLogger("JechTransformer");
    private final JechClassTransformer transformer;
    private final Set<String> targets;

    public JechCoreMod() {
        InputStream is = JechClassTransformer.class.getClassLoader().getResourceAsStream("me/towdium/jecharacters/targets.json");
        if (is == null) {
            throw new RuntimeException("Could not find targets.json. JechTransformer will not be loaded.");
        }
        JsonObject targets = JsonParser.parseReader(new InputStreamReader(is, StandardCharsets.UTF_8)).getAsJsonObject();
        var transformers = ServiceLoader.load(Transformer.class, JechCoreMod.class.getClassLoader())
                                        .stream()
                                        .map(Provider::get)
                                        .toList();

        // 1. Discover and merge mod-supplied data-driven compat JSONs
        loadModCompatTargets(targets);

        // 2. Load/create user config/jecharacters-extra.json (highest priority)
        JechTargetMerger.loadOrCreateExtraConfig(
                targets,
                FMLPaths.CONFIGDIR.get(),
                log::info,
                log::warn
        );

        transformer = new JechClassTransformer(transformers, targets);
        this.targets = transformer.getTransformers()
                                  .stream()
                                  .map(Transformer::targetClasses)
                                  .flatMap(Set::stream)
                                  .map(name -> name.replace('/', '.'))
                                  .collect(Collectors.toSet());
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
                    String path = cls.replace('.', '/') + ".class";
                    for (ModFileInfo mf : modFiles) {
                        JarContents contents = mf.getFile().getContents();
                        if (contents != null && contents.containsFile(path)) {
                            return true;
                        }
                    }
                    return false;
                }
        );

        for (ModFileInfo modFileInfo : modFiles) {
            IModFile modFile = modFileInfo.getFile();
            JarContents contents = modFile.getContents();
            if (contents == null) {
                continue;
            }
            String primaryModId = modFileInfo.getMods().isEmpty()
                    ? modFile.getFileName()
                    : modFileInfo.getMods().get(0).getModId();
            if ("jecharacters".equals(primaryModId) || "minecraft".equals(primaryModId) || "neoforge".equals(primaryModId)) {
                continue;
            }
            Set<String> seenPaths = new HashSet<>();

            // Standard single file: META-INF/jecharacters.json
            loadFromContents(contents, primaryModId, JechTargetMerger.STANDARD_FILE, seenPaths, targets, ctx);

            // Standard directory: META-INF/jecharacters/**/*.json
            Map<String, String> discoveredInDir = new TreeMap<>();
            try {
                contents.visitContent(JechTargetMerger.STANDARD_DIR, (relativePath, resource) -> {
                    String norm = normalizeResourcePath(relativePath);
                    if (!norm.endsWith(".json")) {
                        return;
                    }
                    try {
                        discoveredInDir.put(norm, new String(resource.readAllBytes(), StandardCharsets.UTF_8));
                    } catch (IOException e) {
                        log.warn("[JechCompat] Failed reading {} from mod '{}': {}", norm, primaryModId, e.getMessage());
                    }
                });
            } catch (Exception e) {
                log.warn("[JechCompat] Failed scanning {} in mod '{}': {}", JechTargetMerger.STANDARD_DIR, primaryModId, e.getMessage());
            }
            for (Map.Entry<String, String> entry : discoveredInDir.entrySet()) {
                if (seenPaths.add(entry.getKey())) {
                    JechTargetMerger.mergeCompatJson(targets, primaryModId, entry.getKey(), entry.getValue(), ctx, log::info, log::warn);
                }
            }

            // Optional neoforge.mods.toml modProperties.jecharacters declaration
            for (IModInfo modInfo : modFileInfo.getMods()) {
                Object prop = modInfo.getModProperties().get(JechTargetMerger.METADATA_KEY);
                if (prop instanceof String s) {
                    loadFromContents(contents, modInfo.getModId(), normalizeResourcePath(s), seenPaths, targets, ctx);
                } else if (prop instanceof Collection<?> col) {
                    for (Object item : col) {
                        if (item instanceof String s) {
                            loadFromContents(contents, modInfo.getModId(), normalizeResourcePath(s), seenPaths, targets, ctx);
                        }
                    }
                }
            }
        }
    }

    private static void loadFromContents(
            JarContents contents,
            String modId,
            String resourcePath,
            Set<String> seenPaths,
            JsonObject targets,
            JechTargetMerger.CompatContext ctx
    ) {
        if (resourcePath.isEmpty() || !seenPaths.add(resourcePath)) {
            return;
        }
        JarResource resource = contents.get(resourcePath);
        if (resource == null) {
            return;
        }
        try {
            String raw = new String(resource.readAllBytes(), StandardCharsets.UTF_8);
            JechTargetMerger.mergeCompatJson(targets, modId, resourcePath, raw, ctx, log::info, log::warn);
        } catch (IOException e) {
            log.warn("[JechCompat] Failed reading {} from mod '{}': {}", resourcePath, modId, e.getMessage());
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
    public ProcessorName name() {
        return new ProcessorName("jecharacters", "coremod");
    }

    @Override
    public boolean handlesClass(SelectionContext context) {
        if (context.empty()) return false;
        return targets.contains(context.type().getClassName());
    }

    @Override
    public ComputeFlags processClass(TransformationContext context) {
        if (transformer.transform(context.node())) {
            context.audit("jecharacters", "applied");
            return ComputeFlags.COMPUTE_FRAMES;
        }
        return ComputeFlags.NO_REWRITE;
    }
}
