package me.towdium.jecharacters.forge;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import cpw.mods.modlauncher.LaunchPluginHandler;
import cpw.mods.modlauncher.Launcher;
import cpw.mods.modlauncher.serviceapi.ILaunchPluginService;
import me.towdium.jecharacters.asm.ITransformer;
import me.towdium.jecharacters.asm.JechClassTransformer;
import me.towdium.jecharacters.asm.JechTargetMerger;
import me.towdium.jecharacters.asm.transformers.ContainsTransformer;
import me.towdium.jecharacters.asm.transformers.EqualsTransformer;
import me.towdium.jecharacters.asm.transformers.RegExpTransformer;
import me.towdium.jecharacters.asm.transformers.ShadowLuceneTransformer;
import me.towdium.jecharacters.asm.transformers.StartsWithTransformer;
import me.towdium.jecharacters.asm.transformers.SuffixArrayTransformer;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.loading.LoadingModList;
import net.minecraftforge.fml.loading.moddiscovery.ModFileInfo;
import net.minecraftforge.forgespi.language.IModInfo;
import net.minecraftforge.forgespi.locating.IModFile;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

/**
 * Forge (1.18.2 - 1.20.1) Mixin config plugin that discovers third-party mod data-driven
 * {@code META-INF/jecharacters.json} / {@code META-INF/jecharacters/**&#47;*.json} / {@code mods.toml}
 * compat declarations and {@code config/jecharacters-extra.json}, then registers a dedicated
 * {@link ILaunchPluginService} on ModLauncher's {@link LaunchPluginHandler} without requiring
 * an {@code ITransformationService}.
 */
public final class JechForgeMixinPlugin implements IMixinConfigPlugin {

    private static final Logger LOG = LogManager.getLogger("JechForgeCompat");
    private static final AtomicBoolean INSTALLED = new AtomicBoolean(false);
    private static final String SUFFIX_CLASS = "net/minecraft/client/searchtree/SuffixArray";

    @Override
    public void onLoad(String mixinPackage) {
        if (!INSTALLED.compareAndSet(false, true)) {
            return;
        }
        try {
            installCompatLaunchPlugin();
        } catch (Throwable t) {
            LOG.error("[JechCompat] Failed to initialize Forge data-driven compat hook; built-in JS coremod remains active", t);
        }
    }

    private static void installCompatLaunchPlugin() {
        JsonObject targets = createEmptyTargets(SUFFIX_CLASS);
        int discovered = loadModCompatTargets(targets);
        JechTargetMerger.loadOrCreateExtraConfig(
                targets,
                FMLPaths.CONFIGDIR.get(),
                LOG::info,
                LOG::warn
        );

        List<ITransformer> transformers = Arrays.<ITransformer>asList(
                new ContainsTransformer(),
                new EqualsTransformer(),
                new RegExpTransformer(),
                new StartsWithTransformer(),
                new SuffixArrayTransformer(),
                new ShadowLuceneTransformer()
        );
        JechClassTransformer jct = new JechClassTransformer(transformers, targets);

        Set<String> targetClasses = new HashSet<String>();
        for (ITransformer tf : jct.getTransformers()) {
            targetClasses.addAll(tf.targetClasses());
        }
        if (targetClasses.isEmpty()) {
            return;
        }

        if (registerLaunchPlugin(new JechCompatLaunchPlugin(jct, targetClasses))) {
            LOG.info("[JechCompat] Registered Forge launch plugin for {} data-driven target class(es) (from {} mod compat file(s) + extra config)",
                    targetClasses.size(), discovered);
        }
    }

    private static int loadModCompatTargets(JsonObject targets) {
        LoadingModList modList = LoadingModList.get();
        if (modList == null) {
            return 0;
        }
        List<ModFileInfo> modFiles = new ArrayList<ModFileInfo>(modList.getModFiles());
        modFiles.sort(Comparator.comparing(mf -> mf.getFile().getFileName()));

        Set<String> loadedModIds = new HashSet<String>();
        for (IModInfo modInfo : modList.getMods()) {
            loadedModIds.add(modInfo.getModId());
        }

        JechTargetMerger.CompatContext ctx = new JechTargetMerger.CompatContext(
                "forge",
                "mojang,srg",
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

        int fileCount = 0;
        for (ModFileInfo modFileInfo : modFiles) {
            IModFile modFile = modFileInfo.getFile();
            String primaryModId = modFileInfo.getMods().isEmpty()
                    ? modFile.getFileName()
                    : modFileInfo.getMods().get(0).getModId();
            if ("jecharacters".equals(primaryModId) || "minecraft".equals(primaryModId) || "forge".equals(primaryModId)) {
                continue;
            }
            Set<String> seenPaths = new HashSet<String>();

            if (loadFromModFile(modFile, primaryModId, JechTargetMerger.STANDARD_FILE, seenPaths, targets, ctx)) {
                fileCount++;
            }

            Path dir = modFile.findResource("META-INF", "jecharacters");
            if (dir != null && Files.isDirectory(dir)) {
                try (Stream<Path> walk = Files.walk(dir)) {
                    List<Path> jsonFiles = new ArrayList<Path>();
                    walk.filter(Files::isRegularFile)
                            .filter(p -> p.getFileName().toString().endsWith(".json"))
                            .forEach(jsonFiles::add);
                    jsonFiles.sort(Comparator.comparing(p -> dir.relativize(p).toString()));
                    for (Path file : jsonFiles) {
                        String rel = JechTargetMerger.STANDARD_DIR + "/" + dir.relativize(file).toString().replace('\\', '/');
                        if (seenPaths.add(rel) && mergeFile(file, primaryModId, rel, targets, ctx)) {
                            fileCount++;
                        }
                    }
                } catch (IOException e) {
                    LOG.warn("[JechCompat] Failed scanning {} in mod '{}': {}", JechTargetMerger.STANDARD_DIR, primaryModId, e.getMessage());
                }
            }

            for (IModInfo modInfo : modFileInfo.getMods()) {
                Object prop = modInfo.getModProperties().get(JechTargetMerger.METADATA_KEY);
                if (prop instanceof String) {
                    if (loadFromModFile(modFile, modInfo.getModId(), normalizeResourcePath((String) prop), seenPaths, targets, ctx)) {
                        fileCount++;
                    }
                } else if (prop instanceof Collection) {
                    for (Object item : (Collection<?>) prop) {
                        if (item instanceof String) {
                            if (loadFromModFile(modFile, modInfo.getModId(), normalizeResourcePath((String) item), seenPaths, targets, ctx)) {
                                fileCount++;
                            }
                        }
                    }
                }
            }
        }
        return fileCount;
    }

    private static boolean loadFromModFile(
            IModFile modFile,
            String modId,
            String resourcePath,
            Set<String> seenPaths,
            JsonObject targets,
            JechTargetMerger.CompatContext ctx
    ) {
        if (resourcePath.isEmpty() || !seenPaths.add(resourcePath)) {
            return false;
        }
        Path found = modFile.findResource(resourcePath.split("/"));
        if (found != null && Files.isRegularFile(found)) {
            return mergeFile(found, modId, resourcePath, targets, ctx);
        }
        return false;
    }

    private static boolean mergeFile(
            Path file,
            String modId,
            String sourceLabel,
            JsonObject targets,
            JechTargetMerger.CompatContext ctx
    ) {
        try {
            String raw = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            JechTargetMerger.MergeStats stats = JechTargetMerger.mergeCompatJson(
                    targets, modId, sourceLabel, raw, ctx, LOG::info, LOG::warn);
            return stats.totalApplied() > 0;
        } catch (IOException e) {
            LOG.warn("[JechCompat] Failed reading {} from mod '{}': {}", sourceLabel, modId, e.getMessage());
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private static boolean registerLaunchPlugin(ILaunchPluginService plugin) {
        try {
            Launcher launcher = Launcher.INSTANCE;
            if (launcher == null) {
                LOG.warn("[JechCompat] ModLauncher Launcher.INSTANCE is null; skipping Forge compat launch plugin registration");
                return false;
            }
            Field launchPluginsField = Launcher.class.getDeclaredField("launchPlugins");
            launchPluginsField.setAccessible(true);
            LaunchPluginHandler handler = (LaunchPluginHandler) launchPluginsField.get(launcher);
            if (handler == null) {
                return false;
            }
            Field pluginsField = LaunchPluginHandler.class.getDeclaredField("plugins");
            pluginsField.setAccessible(true);
            Map<String, ILaunchPluginService> plugins = (Map<String, ILaunchPluginService>) pluginsField.get(handler);
            try {
                plugins.put(plugin.name(), plugin);
            } catch (UnsupportedOperationException e) {
                Map<String, ILaunchPluginService> mutable = new LinkedHashMap<String, ILaunchPluginService>(plugins);
                mutable.put(plugin.name(), plugin);
                pluginsField.set(handler, mutable);
            }
            return true;
        } catch (Throwable t) {
            LOG.error("[JechCompat] Reflection hook on ModLauncher LaunchPluginHandler failed", t);
            return false;
        }
    }

    private static JsonObject createEmptyTargets(String suffixClassName) {
        JsonObject root = new JsonObject();
        root.addProperty("suffixClassName", suffixClassName);
        root.add("removals", new JsonArray());
        for (String section : new String[]{"contains", "equals", "suffix", "regExp", "startsWith", "lucene"}) {
            JsonObject obj = new JsonObject();
            obj.add("default", new JsonArray());
            obj.add("additional", new JsonArray());
            root.add(section, obj);
        }
        return root;
    }

    private static String normalizeResourcePath(String path) {
        if (path == null) return "";
        String clean = path.trim().replace('\\', '/');
        while (clean.startsWith("/")) {
            clean = clean.substring(1);
        }
        return clean;
    }

    private static final class JechCompatLaunchPlugin implements ILaunchPluginService {

        private static final EnumSet<Phase> NONE = EnumSet.noneOf(Phase.class);
        private static final EnumSet<Phase> AFTER = EnumSet.of(Phase.AFTER);

        private final JechClassTransformer transformer;
        private final Set<String> targetClasses;

        private JechCompatLaunchPlugin(JechClassTransformer transformer, Set<String> targetClasses) {
            this.transformer = transformer;
            this.targetClasses = targetClasses;
        }

        @Override
        public String name() {
            return "jech_compat";
        }

        @Override
        public EnumSet<Phase> handlesClass(Type classType, boolean isEmpty) {
            if (isEmpty || classType == null) {
                return NONE;
            }
            return targetClasses.contains(classType.getInternalName()) ? AFTER : NONE;
        }

        @Override
        public boolean processClass(Phase phase, ClassNode classNode, Type classType) {
            return phase == Phase.AFTER && transformer.transform(classNode);
        }

        @Override
        public int processClassWithFlags(Phase phase, ClassNode classNode, Type classType, String reason) {
            if (phase == Phase.AFTER && transformer.transform(classNode)) {
                return ComputeFlags.COMPUTE_FRAMES;
            }
            return ComputeFlags.NO_REWRITE;
        }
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
