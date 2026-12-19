package me.towdium.jecharacters.probe.analyzer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.towdium.jecharacters.probe.model.ProbeManifest;
import me.towdium.jecharacters.probe.model.ProbeManifest.AdvisorySite;
import me.towdium.jecharacters.probe.model.ProbeManifest.ExistingTargetInfo;
import me.towdium.jecharacters.probe.model.ProbeManifest.ProbeCandidate;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * Static bytecode scanner for Minecraft mod jars.
 *
 * <p>Identifies all methods invoking JECh-transformable string/regex/suffix operations, cross-checks
 * against existing {@code generate.yaml} entries (catching signature drift / broken compat), scores
 * each candidate by search/UI relevance, and emits a {@link ProbeManifest} plus a Markdown static
 * analysis report.
 */
public class ModJarScanner {

    public static final String DEFAULT_NEOFORGE_SUFFIX = "net/minecraft/client/searchtree/SuffixArray";
    public static final String DEFAULT_FABRIC_SUFFIX = "net/minecraft/class_1128";

    private static final Set<String> IGNORED_SHADED_PREFIXES = Set.of(
            "org/apache/", "com/google/", "io/netty/", "org/slf4j/", "org/objectweb/",
            "org/yaml/", "com/fasterxml/", "kotlin/", "kotlinx/", "scala/", "javax/",
            "jakarta/", "org/jetbrains/", "org/intellij/", "it/unimi/dsi/", "net/bytebuddy/",
            "org/spongepowered/", "cpw/mods/", "net/neoforged/", "net/minecraftforge/",
            "net/fabricmc/", "me/towdium/jecharacters/", "me/towdium/pinin/"
    );

    private static final List<String> STRONG_SEARCH_KEYWORDS = List.of(
            "search", "filter", "query", "matcher", "matches", "predicate", "lookup", "suggest", "autocomplete"
    );

    private static final List<String> UI_CLASS_KEYWORDS = List.of(
            "screen", "gui", "widget", "terminal", "menu", "book", "manual", "guide", "catalog",
            "picker", "browser", "list", "grid", "panel", "overlay", "sidebar", "selector", "tab",
            "dialog", "window", "view", "inventory", "storage", "craft", "recipe", "config", "option",
            "shop", "trade", "market", "quest", "bestiary", "waypoint", "map", "emote", "stat",
            "jei", "emi", "rei", "client", "chest", "vault", "backpack", "slot", "entry"
    );

    private static final List<String> UI_METHOD_KEYWORDS = List.of(
            "search", "filter", "match", "query", "find", "accept", "test", "predicate", "refresh",
            "update", "rebuild", "sort", "populate", "visible", "contains", "lookup", "suggest",
            "complete", "apply", "display", "compare", "rank", "check", "select", "entries", "candidates"
    );

    private static final List<String> NEGATIVE_KEYWORDS = List.of(
            "datagen", "provider", "codec", "serializer", "deserializer", "packet", "payload",
            "network", "nbt", "loottable", "worldgen", "biome", "mixin", "command", "argument",
            "migration", "upgrade", "schema", "parser", "lexer", "tokenizer", "logger", "crash",
            "telemetry", "analytics", "gradle", "buildinfo", "compattest"
    );

    private static final Set<String> MC_TEXT_OR_UI_REFS = Set.of(
            "net/minecraft/world/item/ItemStack", "net/minecraft/class_1799",
            "net/minecraft/network/chat/Component", "net/minecraft/class_2561",
            "net/minecraft/network/chat/FormattedText", "net/minecraft/class_5348",
            "net/minecraft/client/gui/components/EditBox", "net/minecraft/class_342",
            "net/minecraft/client/gui/screens/Screen", "net/minecraft/class_437",
            "net/minecraft/client/gui/screens/inventory/AbstractContainerScreen", "net/minecraft/class_465",
            "net/minecraft/client/gui/components/AbstractWidget", "net/minecraft/class_339",
            "net/minecraft/client/gui/components/ObjectSelectionList", "net/minecraft/class_4280",
            "net/minecraft/client/gui/components/AbstractSelectionList", "net/minecraft/class_350"
    );

    private static final Pattern LAMBDA_NAME_PATTERN = Pattern.compile("lambda\\$([^$]+)\\$\\d+");
    private static final Pattern TOML_KEY_VALUE = Pattern.compile("^\\s*([a-zA-Z0-9_]+)\\s*=\\s*\"([^\"]*)\"");

    public static final class ScanOptions {
        public List<Path> jars = new ArrayList<>();
        public String loader = "neoforge";
        public String mcVersion = "1.21.1";
        public String probeId = "local";
        public String issueType = "missing";
        public String issueNumber = "";
        public String repository = "";
        public String issueUrl = "";
        public String modNameOverride = "";
        public String modVersionOverride = "";
        public String sourceUrl = "";
        public Path generateYamlPath = null;
        public Path mappingYamlPath = null;
        public List<String> extraPackages = new ArrayList<>();
        public int maxCandidates = 80;
    }

    public static final class ScanResult {
        public ProbeManifest manifest;
        public int totalClassesScanned;
        public int totalMethodsScanned;
        public int rawCandidateMatches;
        public int skippedShadedClasses;
        public String markdownReport;
    }

    public ScanResult scan(ScanOptions options) throws IOException {
        if (options.jars == null || options.jars.isEmpty()) {
            throw new IllegalArgumentException("At least one target mod jar is required");
        }

        boolean isFabric = "fabric".equalsIgnoreCase(options.loader);
        boolean isUnobfuscated = options.mcVersion != null && options.mcVersion.trim().startsWith("26.");
        boolean remapFabric = isFabric && !isUnobfuscated;
        String suffixClass = remapFabric ? DEFAULT_FABRIC_SUFFIX : DEFAULT_NEOFORGE_SUFFIX;

        Map<String, List<String>> existingYaml = GenerateYamlHelper.readGenerateYaml(options.generateYamlPath);
        Map<String, String> mappings = GenerateYamlHelper.readMappingYaml(options.mappingYamlPath);

        // Map (type + "|" + runtimeTarget) -> originalYamlTarget
        Map<String, String> configuredLookup = new HashMap<>();
        List<ConfiguredEntry> configuredEntries = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : existingYaml.entrySet()) {
            String type = entry.getKey();
            for (String rawTarget : entry.getValue()) {
                String runtimeTarget = remapFabric ? GenerateYamlHelper.applyFabricMapping(rawTarget, mappings) : rawTarget;
                configuredLookup.put(type + "|" + runtimeTarget, rawTarget);
                configuredEntries.add(new ConfiguredEntry(type, rawTarget, runtimeTarget));
            }
        }

        ScanAccumulator acc = new ScanAccumulator(suffixClass, isFabric, options.extraPackages);
        for (Path jarPath : options.jars) {
            if (!Files.isRegularFile(jarPath)) {
                throw new IOException("Jar file does not exist: " + jarPath);
            }
            if (acc.primaryFileName.isEmpty()) {
                acc.primaryFileName = jarPath.getFileName().toString();
                acc.primarySha256 = sha256(jarPath);
            }
            scanZipFile(jarPath, acc);
        }

        ProbeManifest manifest = new ProbeManifest();
        manifest.schemaVersion = ProbeManifest.CURRENT_SCHEMA_VERSION;
        manifest.probeId = options.probeId;
        manifest.createdAt = Instant.now().toString();
        manifest.loader = options.loader.toLowerCase(Locale.ROOT);
        manifest.mcVersion = options.mcVersion;
        manifest.issueType = options.issueType;
        manifest.issueNumber = options.issueNumber != null ? options.issueNumber : "";
        manifest.repository = options.repository != null ? options.repository : "";
        manifest.issueUrl = options.issueUrl != null ? options.issueUrl : "";
        manifest.suffixClassName = suffixClass;

        manifest.targetMod.modIds = new ArrayList<>(acc.modIds);
        manifest.targetMod.name = !options.modNameOverride.isBlank()
                ? options.modNameOverride
                : (!acc.modDisplayName.isEmpty() ? acc.modDisplayName
                : (!acc.modIds.isEmpty() ? acc.modIds.iterator().next() : acc.primaryFileName));
        manifest.targetMod.version = !options.modVersionOverride.isBlank() ? options.modVersionOverride : acc.modVersion;
        manifest.targetMod.fileName = acc.primaryFileName;
        manifest.targetMod.sha256 = acc.primarySha256;
        manifest.targetMod.sourceUrl = options.sourceUrl != null ? options.sourceUrl : "";
        manifest.targetMod.packages = computeDominantPackages(acc.packageCounts, options.extraPackages);

        // Cross-check existing generate.yaml targets that match this mod's classes or dominant packages
        Set<String> dominantPackages = new LinkedHashSet<>(manifest.targetMod.packages);
        for (ConfiguredEntry ce : configuredEntries) {
            String dotClass = extractDotClass(ce.runtimeTarget);
            boolean classPresent = acc.presentClasses.contains(dotClass);
            boolean pkgMatches = matchesAnyPackage(dotClass, dominantPackages);
            if (!classPresent && !pkgMatches) {
                continue;
            }
            ExistingTargetInfo info = new ExistingTargetInfo();
            info.type = ce.type;
            info.target = ce.rawTarget;
            info.mappedTarget = ce.runtimeTarget;
            if (acc.presentMethods.contains(ce.runtimeTarget)) {
                info.status = "PRESENT";
                info.detail = "Method signature verified in jar";
            } else if (classPresent) {
                info.status = "MISSING_IN_JAR";
                List<String> sameName = acc.methodsByClassAndName
                        .getOrDefault(dotClass + ":" + extractMethodName(ce.runtimeTarget), List.of());
                if (!sameName.isEmpty()) {
                    info.detail = "Class exists, signature changed! Nearby methods: " + String.join(", ", sameName);
                } else {
                    info.detail = "Class exists in jar, but target method signature was not found (possible lambda renumbering or refactor)";
                }
            } else {
                info.status = "CLASS_NOT_IN_JAR";
                info.detail = "Package belongs to this mod, but class was not found in jar (renamed or removed)";
            }
            manifest.existingTargets.add(info);
        }

        // Convert raw scored hits into deduplicated ProbeCandidates
        List<ProbeCandidate> allCandidates = new ArrayList<>();
        for (RawCandidate raw : acc.rawCandidates.values()) {
            boolean already = configuredLookup.containsKey(raw.type + "|" + raw.target);
            if (!already) {
                // Filter out very noisy low-score entries
                if ("equals".equals(raw.type) && raw.score < 45) continue;
                if (!"suffix".equals(raw.type) && raw.score < 15) continue;
            }
            ProbeCandidate c = new ProbeCandidate();
            c.type = raw.type;
            c.target = raw.target;
            c.owner = raw.owner;
            c.methodName = raw.methodName;
            c.methodDesc = raw.methodDesc;
            c.score = raw.score;
            c.alreadyConfigured = already;
            c.sourceJar = raw.sourceJar;
            c.signals = new ArrayList<>(raw.signals);
            c.callPatterns = new ArrayList<>(raw.callPatterns);

            if (already) {
                c.tier = "existing";
                c.mode = "existing";
            } else if ("suffix".equals(raw.type)) {
                c.tier = "high";
                c.mode = "active";
            } else if ("equals".equals(raw.type)) {
                c.tier = raw.score >= 60 ? "medium" : "low";
                c.mode = "observe"; // never aggressively rewrite String.equals without confirmation
            } else if (raw.score >= 45) {
                c.tier = "high";
                c.mode = "active";
            } else if (raw.score >= 25) {
                c.tier = "medium";
                c.mode = "active";
            } else {
                c.tier = "low";
                c.mode = "observe";
            }
            allCandidates.add(c);
        }

        // Rank: existing targets first, then highest score, then deterministic target name
        allCandidates.sort(Comparator
                .comparing((ProbeCandidate c) -> c.alreadyConfigured, Comparator.reverseOrder())
                .thenComparingInt((ProbeCandidate c) -> c.score).reversed()
                .thenComparing(c -> c.target));

        int max = Math.max(10, options.maxCandidates);
        List<ProbeCandidate> selected = new ArrayList<>();
        for (ProbeCandidate c : allCandidates) {
            if (selected.size() >= max && !c.alreadyConfigured) {
                break;
            }
            c.id = selected.size() + 1;
            selected.add(c);
        }
        manifest.candidates = selected;

        // Top advisory sites (unsupported search methods like String.indexOf / equalsIgnoreCase)
        acc.advisories.sort(Comparator.comparingInt((AdvisorySite a) -> a.score).reversed().thenComparing(a -> a.target));
        manifest.advisories = new ArrayList<>(acc.advisories.subList(0, Math.min(20, acc.advisories.size())));

        ScanResult result = new ScanResult();
        result.manifest = manifest;
        result.totalClassesScanned = acc.totalClassesScanned;
        result.totalMethodsScanned = acc.totalMethodsScanned;
        result.rawCandidateMatches = acc.rawCandidates.size();
        result.skippedShadedClasses = acc.skippedShadedClasses;
        result.markdownReport = renderStaticReport(result);
        return result;
    }

    private void scanZipFile(Path jarPath, ScanAccumulator acc) throws IOException {
        String rootName = jarPath.getFileName().toString();
        try (ZipFile zip = new ZipFile(jarPath.toFile())) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) continue;
                String name = entry.getName();
                try (InputStream is = zip.getInputStream(entry)) {
                    if (name.equals("fabric.mod.json")) {
                        parseFabricModJson(is, acc, true);
                    } else if (name.equals("META-INF/neoforge.mods.toml") || name.equals("META-INF/mods.toml")) {
                        parseModsToml(is, acc, true);
                    } else if (name.endsWith(".class") && !name.equals("module-info.class") && !name.endsWith("/package-info.class")) {
                        scanClassBytes(is.readAllBytes(), rootName, acc);
                    } else if (name.endsWith(".jar")) {
                        scanNestedJar(is, rootName + "!" + name, acc, 1);
                    }
                } catch (Exception ignored) {
                }
            }
        }
    }

    private void scanNestedJar(InputStream is, String label, ScanAccumulator acc, int depth) throws IOException {
        if (depth > 3) return;
        byte[] bytes = is.readAllBytes();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                String name = entry.getName();
                byte[] entryBytes = readEntryBytes(zis);
                if (name.equals("fabric.mod.json")) {
                    parseFabricModJson(new ByteArrayInputStream(entryBytes), acc, false);
                } else if (name.equals("META-INF/neoforge.mods.toml") || name.equals("META-INF/mods.toml")) {
                    parseModsToml(new ByteArrayInputStream(entryBytes), acc, false);
                } else if (name.endsWith(".class") && !name.equals("module-info.class")) {
                    scanClassBytes(entryBytes, label, acc);
                } else if (name.endsWith(".jar")) {
                    scanNestedJar(new ByteArrayInputStream(entryBytes), label + "!" + name, acc, depth + 1);
                }
            }
        }
    }

    private static byte[] readEntryBytes(ZipInputStream zis) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = zis.read(buf)) != -1) {
            baos.write(buf, 0, n);
        }
        return baos.toByteArray();
    }

    private void scanClassBytes(byte[] bytes, String sourceJar, ScanAccumulator acc) {
        ClassNode cn = new ClassNode();
        try {
            ClassReader cr = new ClassReader(bytes);
            cr.accept(cn, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        } catch (Exception e) {
            return;
        }
        if (cn.name == null) return;

        if (isIgnoredShadedClass(cn.name, acc.extraPackageSlashes)) {
            acc.skippedShadedClasses++;
            return;
        }

        acc.totalClassesScanned++;
        String dotClass = cn.name.replace('/', '.');
        acc.presentClasses.add(dotClass);
        recordPackage(dotClass, acc.packageCounts);

        List<String> mixinTargetOwners = extractMixinTargets(cn);
        boolean isMixinClass = !mixinTargetOwners.isEmpty();

        int classScore = 0;
        List<String> classSignals = new ArrayList<>();
        String lowerClass = dotClass.toLowerCase(Locale.ROOT);

        for (String kw : STRONG_SEARCH_KEYWORDS) {
            if (lowerClass.contains(kw)) {
                classScore += 22;
                classSignals.add("class:" + kw);
                break;
            }
        }
        int uiClassHits = 0;
        for (String kw : UI_CLASS_KEYWORDS) {
            if (lowerClass.contains(kw)) {
                uiClassHits++;
                classSignals.add("class-ui:" + kw);
                if (uiClassHits >= 2) break;
            }
        }
        classScore += uiClassHits * 12;

        if (cn.superName != null && (MC_TEXT_OR_UI_REFS.contains(cn.superName)
                || cn.superName.toLowerCase(Locale.ROOT).contains("screen")
                || cn.superName.toLowerCase(Locale.ROOT).contains("widget")
                || cn.superName.toLowerCase(Locale.ROOT).contains("gui"))) {
            classScore += 18;
            classSignals.add("extends-ui");
        }
        if (cn.interfaces != null) {
            for (String itf : cn.interfaces) {
                if (itf.equals("java/util/function/Predicate")
                        || itf.equals("java/util/function/BiPredicate")
                        || itf.equals("java/util/Comparator")) {
                    classScore += 12;
                    classSignals.add("implements-filter");
                    break;
                }
            }
        }
        for (String neg : NEGATIVE_KEYWORDS) {
            if (lowerClass.contains(neg)) {
                classScore -= 18;
                classSignals.add("penalty-class:" + neg);
                break;
            }
        }
        for (String extra : acc.extraPackageSlashes) {
            if (cn.name.startsWith(extra)) {
                classScore += 10;
                classSignals.add("extra-pkg-hint");
                break;
            }
        }

        for (MethodNode mn : cn.methods) {
            acc.totalMethodsScanned++;
            String targetStr = dotClass + ":" + mn.name + mn.desc;
            acc.presentMethods.add(targetStr);
            acc.methodsByClassAndName
                    .computeIfAbsent(dotClass + ":" + mn.name, k -> new ArrayList<>())
                    .add(mn.name + mn.desc);

            if ("<clinit>".equals(mn.name) || "toString".equals(mn.name) || "hashCode".equals(mn.name)) {
                continue;
            }

            EnumMap<CandidateType, Set<String>> matchedTypes = new EnumMap<>(CandidateType.class);
            Set<String> advisoryPatterns = new LinkedHashSet<>();
            boolean hasCaseFold = false;
            boolean hasTextOrUiRef = false;
            boolean hasSplitOrTrim = false;

            for (AbstractInsnNode insn : mn.instructions) {
                if (insn instanceof MethodInsnNode min) {
                    inspectMethodCall(min, matchedTypes, advisoryPatterns);
                    if ("toLowerCase".equals(min.name) || "toUpperCase".equals(min.name)) {
                        hasCaseFold = true;
                    } else if ("trim".equals(min.name) || "strip".equals(min.name) || "split".equals(min.name)) {
                        hasSplitOrTrim = true;
                    }
                    if (MC_TEXT_OR_UI_REFS.contains(min.owner)
                            || "getHoverName".equals(min.name)
                            || "getDisplayName".equals(min.name)
                            || "getTooltipLines".equals(min.name)
                            || "getString".equals(min.name)
                            || "getValue".equals(min.name)) {
                        hasTextOrUiRef = true;
                    }
                } else if (insn instanceof InvokeDynamicInsnNode indy) {
                    if (indy.bsmArgs != null && indy.bsmArgs.length >= 2 && indy.bsmArgs[1] instanceof Handle h) {
                        inspectHandle(h, matchedTypes);
                    }
                } else if (insn instanceof TypeInsnNode tin) {
                    if (tin.getOpcode() == Opcodes.NEW && tin.desc.equals(acc.suffixClassName)) {
                        matchedTypes.computeIfAbsent(CandidateType.SUFFIX, k -> new LinkedHashSet<>())
                                .add("new " + acc.suffixClassName);
                    }
                }
            }

            if (matchedTypes.isEmpty() && advisoryPatterns.isEmpty()) {
                continue;
            }

            int methodScore = classScore;
            List<String> methodSignals = new ArrayList<>(classSignals);
            String effectiveName = extractEffectiveMethodName(mn.name).toLowerCase(Locale.ROOT);
            for (String kw : STRONG_SEARCH_KEYWORDS) {
                if (effectiveName.contains(kw)) {
                    methodScore += 24;
                    methodSignals.add("method:" + kw);
                    break;
                }
            }
            for (String kw : UI_METHOD_KEYWORDS) {
                if (effectiveName.contains(kw) && !STRONG_SEARCH_KEYWORDS.contains(kw)) {
                    methodScore += 10;
                    methodSignals.add("method-ui:" + kw);
                    break;
                }
            }
            if (mn.desc.contains("Ljava/lang/String;")) {
                methodScore += 8;
                methodSignals.add("param:String");
            }
            if (mn.desc.endsWith(")Z")) {
                methodScore += 8;
                methodSignals.add("returns:boolean");
            }
            if (mn.desc.contains("ItemStack") || mn.desc.contains("class_1799")
                    || mn.desc.contains("Component") || mn.desc.contains("class_2561")) {
                methodScore += 14;
                methodSignals.add("param:ItemStack/Component");
            }
            if (hasCaseFold) {
                methodScore += 14;
                methodSignals.add("calls:toLowerCase");
            }
            if (hasSplitOrTrim) {
                methodScore += 6;
                methodSignals.add("calls:trim/split");
            }
            if (hasTextOrUiRef) {
                methodScore += 14;
                methodSignals.add("refs:MC-UI/Text");
            }
            if ("equals".equals(mn.name) && "(Ljava/lang/Object;)Z".equals(mn.desc)) {
                methodScore -= 40;
                methodSignals.add("penalty:Object.equals");
            }

            for (Map.Entry<CandidateType, Set<String>> e : matchedTypes.entrySet()) {
                CandidateType ct = e.getKey();
                int typeBonus = switch (ct) {
                    case SUFFIX -> 45;
                    case CONTAINS -> 24;
                    case REGEXP -> 22;
                    case STARTS_WITH -> 18;
                    case EQUALS -> 0;
                };
                int finalScore = methodScore + typeBonus;
                List<String> effectiveOwners = isMixinClass ? mixinTargetOwners : List.of(cn.name);
                for (String effectiveOwner : effectiveOwners) {
                    String effectiveTarget = effectiveOwner.replace('/', '.') + ":" + mn.name + mn.desc;
                    String key = ct.yamlKey + "|" + effectiveTarget;
                    RawCandidate existing = acc.rawCandidates.get(key);
                    if (existing == null || finalScore > existing.score) {
                        RawCandidate rc = new RawCandidate();
                        rc.type = ct.yamlKey;
                        rc.target = effectiveTarget;
                        rc.owner = effectiveOwner;
                        rc.methodName = mn.name;
                        rc.methodDesc = mn.desc;
                        rc.score = finalScore;
                        rc.sourceJar = sourceJar;
                        rc.signals = new ArrayList<>(methodSignals);
                        if (isMixinClass) {
                            String simpleMixin = dotClass.substring(dotClass.lastIndexOf('.') + 1);
                            rc.signals.add("mixin-from:" + simpleMixin);
                        }
                        rc.callPatterns = new ArrayList<>(e.getValue());
                        acc.rawCandidates.put(key, rc);
                    }
                }
            }

            if (!advisoryPatterns.isEmpty() && methodScore >= 30 && matchedTypes.isEmpty()) {
                AdvisorySite adv = new AdvisorySite();
                adv.pattern = String.join(", ", advisoryPatterns);
                adv.target = targetStr;
                adv.score = methodScore;
                adv.signals = new ArrayList<>(methodSignals);
                acc.advisories.add(adv);
            }
        }
    }

    private static void inspectMethodCall(
            MethodInsnNode min,
            EnumMap<CandidateType, Set<String>> matchedTypes,
            Set<String> advisories
    ) {
        int op = min.getOpcode();
        if (op == Opcodes.INVOKEVIRTUAL || op == Opcodes.INVOKESPECIAL) {
            if ("java/lang/String".equals(min.owner)) {
                if ("contains".equals(min.name) && "(Ljava/lang/CharSequence;)Z".equals(min.desc)) {
                    matchedTypes.computeIfAbsent(CandidateType.CONTAINS, k -> new LinkedHashSet<>()).add("String.contains");
                } else if ("equals".equals(min.name) && "(Ljava/lang/Object;)Z".equals(min.desc)) {
                    matchedTypes.computeIfAbsent(CandidateType.EQUALS, k -> new LinkedHashSet<>()).add("String.equals");
                } else if ("matches".equals(min.name) && "(Ljava/lang/String;)Z".equals(min.desc)) {
                    matchedTypes.computeIfAbsent(CandidateType.REGEXP, k -> new LinkedHashSet<>()).add("String.matches");
                } else if ("startsWith".equals(min.name) && ("(Ljava/lang/String;)Z".equals(min.desc) || "(Ljava/lang/String;I)Z".equals(min.desc))) {
                    matchedTypes.computeIfAbsent(CandidateType.STARTS_WITH, k -> new LinkedHashSet<>()).add("String.startsWith");
                } else if ("indexOf".equals(min.name) && min.desc.startsWith("(Ljava/lang/String;")) {
                    advisories.add("String.indexOf");
                } else if ("equalsIgnoreCase".equals(min.name) && "(Ljava/lang/String;)Z".equals(min.desc)) {
                    advisories.add("String.equalsIgnoreCase");
                } else if ("regionMatches".equals(min.name)) {
                    advisories.add("String.regionMatches");
                }
            } else if ("java/util/regex/Pattern".equals(min.owner)
                    && "matcher".equals(min.name)
                    && "(Ljava/lang/CharSequence;)Ljava/util/regex/Matcher;".equals(min.desc)) {
                matchedTypes.computeIfAbsent(CandidateType.REGEXP, k -> new LinkedHashSet<>()).add("Pattern.matcher");
            }
        } else if (op == Opcodes.INVOKESTATIC) {
            if ("kotlin/text/StringsKt".equals(min.owner) && "contains".equals(min.name)
                    && ("(Ljava/lang/CharSequence;Ljava/lang/CharSequence;Z)Z".equals(min.desc)
                    || "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;)Z".equals(min.desc))) {
                matchedTypes.computeIfAbsent(CandidateType.CONTAINS, k -> new LinkedHashSet<>()).add("StringsKt.contains");
            } else if ("org/apache/commons/lang3/StringUtils".equals(min.owner)
                    && "containsIgnoreCase".equals(min.name)
                    && "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;)Z".equals(min.desc)) {
                matchedTypes.computeIfAbsent(CandidateType.CONTAINS, k -> new LinkedHashSet<>()).add("StringUtils.containsIgnoreCase");
            }
        }
    }

    private static void inspectHandle(Handle h, EnumMap<CandidateType, Set<String>> matchedTypes) {
        if (h.getTag() == Opcodes.H_INVOKEVIRTUAL) {
            if ("java/lang/String".equals(h.getOwner())) {
                if ("contains".equals(h.getName()) && "(Ljava/lang/CharSequence;)Z".equals(h.getDesc())) {
                    matchedTypes.computeIfAbsent(CandidateType.CONTAINS, k -> new LinkedHashSet<>()).add("String::contains");
                } else if ("equals".equals(h.getName()) && "(Ljava/lang/Object;)Z".equals(h.getDesc())) {
                    matchedTypes.computeIfAbsent(CandidateType.EQUALS, k -> new LinkedHashSet<>()).add("String::equals");
                } else if ("matches".equals(h.getName()) && "(Ljava/lang/String;)Z".equals(h.getDesc())) {
                    matchedTypes.computeIfAbsent(CandidateType.REGEXP, k -> new LinkedHashSet<>()).add("String::matches");
                } else if ("startsWith".equals(h.getName()) && ("(Ljava/lang/String;)Z".equals(h.getDesc()) || "(Ljava/lang/String;I)Z".equals(h.getDesc()))) {
                    matchedTypes.computeIfAbsent(CandidateType.STARTS_WITH, k -> new LinkedHashSet<>()).add("String::startsWith");
                }
            } else if ("java/util/regex/Pattern".equals(h.getOwner())
                    && "matcher".equals(h.getName())
                    && "(Ljava/lang/CharSequence;)Ljava/util/regex/Matcher;".equals(h.getDesc())) {
                matchedTypes.computeIfAbsent(CandidateType.REGEXP, k -> new LinkedHashSet<>()).add("Pattern::matcher");
            }
        } else if (h.getTag() == Opcodes.H_INVOKESTATIC) {
            if ("kotlin/text/StringsKt".equals(h.getOwner()) && "contains".equals(h.getName())) {
                matchedTypes.computeIfAbsent(CandidateType.CONTAINS, k -> new LinkedHashSet<>()).add("StringsKt::contains");
            } else if ("org/apache/commons/lang3/StringUtils".equals(h.getOwner()) && "containsIgnoreCase".equals(h.getName())) {
                matchedTypes.computeIfAbsent(CandidateType.CONTAINS, k -> new LinkedHashSet<>()).add("StringUtils::containsIgnoreCase");
            }
        }
    }

    private static List<String> extractMixinTargets(ClassNode cn) {
        List<AnnotationNode> anns = new ArrayList<>();
        if (cn.invisibleAnnotations != null) anns.addAll(cn.invisibleAnnotations);
        if (cn.visibleAnnotations != null) anns.addAll(cn.visibleAnnotations);
        List<String> targets = new ArrayList<>();
        for (AnnotationNode ann : anns) {
            if (!"Lorg/spongepowered/asm/mixin/Mixin;".equals(ann.desc) || ann.values == null) {
                continue;
            }
            for (int i = 0; i + 1 < ann.values.size(); i += 2) {
                Object key = ann.values.get(i);
                Object val = ann.values.get(i + 1);
                if ("value".equals(key) && val instanceof List<?> list) {
                    for (Object elem : list) {
                        if (elem instanceof Type t) {
                            targets.add(t.getInternalName());
                        }
                    }
                } else if ("targets".equals(key) && val instanceof List<?> list) {
                    for (Object elem : list) {
                        if (elem instanceof String s && !s.isBlank()) {
                            String cleaned = s.trim();
                            if (cleaned.startsWith("L") && cleaned.endsWith(";")) {
                                cleaned = cleaned.substring(1, cleaned.length() - 1);
                            }
                            targets.add(cleaned.replace('.', '/'));
                        }
                    }
                }
            }
        }
        return targets;
    }

    private static String extractEffectiveMethodName(String name) {
        Matcher m = LAMBDA_NAME_PATTERN.matcher(name);
        if (m.find()) {
            return m.group(1);
        }
        int idx = name.indexOf("$lambda");
        if (idx > 0) {
            return name.substring(0, idx);
        }
        return name;
    }

    private static boolean isIgnoredShadedClass(String internalName, List<String> extraPackageSlashes) {
        for (String extra : extraPackageSlashes) {
            if (internalName.startsWith(extra)) {
                return false;
            }
        }
        for (String prefix : IGNORED_SHADED_PREFIXES) {
            if (internalName.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static void parseFabricModJson(InputStream is, ScanAccumulator acc, boolean primary) {
        try {
            JsonObject obj = JsonParser.parseString(new String(is.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            String id = obj.has("id") ? obj.get("id").getAsString() : "";
            if (!id.isEmpty()) acc.modIds.add(id);
            if (primary) {
                if (acc.modDisplayName.isEmpty() && obj.has("name")) {
                    acc.modDisplayName = obj.get("name").getAsString();
                }
                if (acc.modVersion.isEmpty() && obj.has("version")) {
                    acc.modVersion = obj.get("version").getAsString();
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static void parseModsToml(InputStream is, ScanAccumulator acc, boolean primary) {
        try {
            String text = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            boolean inModsSection = false;
            for (String line : text.split("\\R")) {
                String trimmed = line.trim();
                if (trimmed.startsWith("[[mods]]")) {
                    inModsSection = true;
                    continue;
                }
                if (trimmed.startsWith("[[") || (trimmed.startsWith("[") && !trimmed.startsWith("[[mods]]"))) {
                    inModsSection = false;
                    continue;
                }
                if (!inModsSection) continue;
                Matcher m = TOML_KEY_VALUE.matcher(trimmed);
                if (m.find()) {
                    String k = m.group(1);
                    String v = m.group(2);
                    if ("modId".equals(k) && !v.isEmpty()) {
                        acc.modIds.add(v);
                    } else if (primary && "displayName".equals(k) && acc.modDisplayName.isEmpty() && !v.isEmpty()) {
                        acc.modDisplayName = v;
                    } else if (primary && "version".equals(k) && acc.modVersion.isEmpty() && !v.isEmpty() && !v.startsWith("${")) {
                        acc.modVersion = v;
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static void recordPackage(String dotClass, Map<String, Integer> counts) {
        int lastDot = dotClass.lastIndexOf('.');
        if (lastDot <= 0) return;
        String pkg = dotClass.substring(0, lastDot);
        String[] parts = pkg.split("\\.");
        int take = Math.min(parts.length, 3);
        if (parts.length >= 2 && (parts[0].equals("com") || parts[0].equals("org") || parts[0].equals("net") || parts[0].equals("io") || parts[0].equals("dev"))) {
            take = Math.min(parts.length, 3);
        } else {
            take = Math.min(parts.length, 2);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < take; i++) {
            if (i > 0) sb.append('.');
            sb.append(parts[i]);
        }
        counts.merge(sb.toString(), 1, Integer::sum);
    }

    private static List<String> computeDominantPackages(Map<String, Integer> counts, List<String> extraPackages) {
        Set<String> result = new LinkedHashSet<>();
        counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(8)
                .forEach(e -> result.add(e.getKey()));
        if (extraPackages != null) {
            for (String ep : extraPackages) {
                if (ep != null && !ep.isBlank()) {
                    result.add(ep.trim().replace('/', '.'));
                }
            }
        }
        return new ArrayList<>(result);
    }

    private static String extractDotClass(String target) {
        int colon = target.indexOf(':');
        return colon > 0 ? target.substring(0, colon) : target;
    }

    private static String extractMethodName(String target) {
        int colon = target.indexOf(':');
        if (colon < 0) return "";
        String rest = target.substring(colon + 1);
        int paren = rest.indexOf('(');
        return paren > 0 ? rest.substring(0, paren) : rest;
    }

    private static boolean matchesAnyPackage(String dotClass, Set<String> pkgs) {
        for (String p : pkgs) {
            if (!p.isEmpty() && (dotClass.startsWith(p + ".") || dotClass.equals(p))) {
                return true;
            }
        }
        return false;
    }

    private static String sha256(Path file) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] data = Files.readAllBytes(file);
            return HexFormat.of().formatHex(md.digest(data));
        } catch (Exception e) {
            throw new IOException("Failed to hash " + file, e);
        }
    }

    private static String renderStaticReport(ScanResult r) {
        ProbeManifest m = r.manifest;
        StringBuilder sb = new StringBuilder();
        sb.append("## Static Bytecode Scan Summary (`").append(m.probeId).append("`)\n\n");
        sb.append("- **Mod**: `").append(m.targetMod.name).append("`")
                .append(" (modIds: `").append(String.join(", ", m.targetMod.modIds)).append("`")
                .append(", version: `").append(m.targetMod.version).append("`)\n");
        sb.append("- **Loader / MC**: `").append(m.loader).append("` / `").append(m.mcVersion).append("`\n");
        sb.append("- **Jar**: `").append(m.targetMod.fileName).append("` (`sha256:").append(m.targetMod.sha256.substring(0, Math.min(12, m.targetMod.sha256.length()))).append("`)\n");
        sb.append("- **Scanned**: `").append(r.totalClassesScanned).append("` classes, `")
                .append(r.totalMethodsScanned).append("` methods (`").append(r.rawCandidateMatches)
                .append("` raw matches -> **`").append(m.candidates.size()).append("` selected probe candidates**)\n");
        sb.append("- **Detected Packages**: `").append(String.join("`, `", m.targetMod.packages)).append("`\n\n");

        List<ExistingTargetInfo> broken = m.existingTargets.stream()
                .filter(e -> !"PRESENT".equals(e.status))
                .toList();
        if (!broken.isEmpty()) {
            sb.append("### Existing JECh Targets With Signature Drift / Missing\n\n");
            for (ExistingTargetInfo e : broken) {
                sb.append("- **[").append(e.status).append("]** `").append(e.type).append("`: `").append(e.target)
                        .append("` — ").append(e.detail).append("\n");
            }
            sb.append("\n");
        }

        long highCount = m.candidates.stream().filter(c -> "high".equals(c.tier)).count();
        long medCount = m.candidates.stream().filter(c -> "medium".equals(c.tier)).count();
        long lowCount = m.candidates.stream().filter(c -> "low".equals(c.tier)).count();
        long existingCount = m.candidates.stream().filter(c -> c.alreadyConfigured).count();
        sb.append("### Selected Probe Candidates (High: ").append(highCount)
                .append(", Medium: ").append(medCount)
                .append(", Low/Observe: ").append(lowCount)
                .append(", Existing: ").append(existingCount).append(")\n\n");

        sb.append("| ID | Tier | Mode | Type | Score | Target | Signals |\n");
        sb.append("| :-: | :-: | :-: | :-: | --: | :--- | :--- |\n");
        int shown = Math.min(35, m.candidates.size());
        for (int i = 0; i < shown; i++) {
            ProbeCandidate c = m.candidates.get(i);
            sb.append("| ").append(c.id)
                    .append(" | `").append(c.tier).append("`")
                    .append(" | `").append(c.mode).append("`")
                    .append(" | `").append(c.type).append("`")
                    .append(" | ").append(c.score)
                    .append(" | `").append(c.target.replace("|", "\\|")).append("`")
                    .append(" | ").append(String.join(", ", c.signals.subList(0, Math.min(4, c.signals.size()))))
                    .append(" |\n");
        }
        if (m.candidates.size() > shown) {
            sb.append("\n_...and ").append(m.candidates.size() - shown).append(" more candidates embedded in `probe-manifest.json`._\n");
        }

        if (!m.advisories.isEmpty()) {
            sb.append("\n### Advisory: Unsupported Search-Like Patterns Detected\n\n");
            sb.append("These methods use string ops JECh does not currently rewrite automatically (`indexOf`, `equalsIgnoreCase`, `regionMatches`):\n\n");
            for (int i = 0; i < Math.min(10, m.advisories.size()); i++) {
                AdvisorySite a = m.advisories.get(i);
                sb.append("- `").append(a.pattern).append("` in `").append(a.target).append("` (score ").append(a.score).append(")\n");
            }
        }
        return sb.toString();
    }

    private enum CandidateType {
        SUFFIX("suffix"),
        CONTAINS("contains"),
        REGEXP("regExp"),
        STARTS_WITH("startsWith"),
        EQUALS("equals");

        final String yamlKey;

        CandidateType(String yamlKey) {
            this.yamlKey = yamlKey;
        }
    }

    private record ConfiguredEntry(String type, String rawTarget, String runtimeTarget) {
    }

    private static final class RawCandidate {
        String type;
        String target;
        String owner;
        String methodName;
        String methodDesc;
        int score;
        String sourceJar;
        List<String> signals;
        List<String> callPatterns;
    }

    private static final class ScanAccumulator {
        final String suffixClassName;
        final boolean isFabric;
        final List<String> extraPackageSlashes = new ArrayList<>();
        final Set<String> modIds = new LinkedHashSet<>();
        String modDisplayName = "";
        String modVersion = "";
        String primaryFileName = "";
        String primarySha256 = "";

        final Set<String> presentClasses = new HashSet<>();
        final Set<String> presentMethods = new HashSet<>();
        final Map<String, List<String>> methodsByClassAndName = new HashMap<>();
        final Map<String, Integer> packageCounts = new TreeMap<>();
        final Map<String, RawCandidate> rawCandidates = new LinkedHashMap<>();
        final List<AdvisorySite> advisories = new ArrayList<>();

        int totalClassesScanned = 0;
        int totalMethodsScanned = 0;
        int skippedShadedClasses = 0;

        ScanAccumulator(String suffixClassName, boolean isFabric, List<String> extraPackages) {
            this.suffixClassName = suffixClassName;
            this.isFabric = isFabric;
            if (extraPackages != null) {
                for (String ep : extraPackages) {
                    if (ep != null && !ep.isBlank()) {
                        extraPackageSlashes.add(ep.trim().replace('.', '/'));
                    }
                }
            }
        }
    }
}
