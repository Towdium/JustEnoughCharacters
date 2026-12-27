package dev.vfyjxf.jechcompat.core;

import dev.vfyjxf.jechcompat.api.spec.CompatSuiteSpec;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Prepares an isolated Minecraft run directory with headless FML config, zh_cn options, mods, and pre-flight checks. */
public final class RunWorkspacePreparer {

    private static final Pattern MOD_DEP_BLOCK = Pattern.compile(
            "(?s)\\[\\[dependencies\\.([^\\]]+)\\]\\](.*?)(?=\\[\\[|\\z)");
    private static final Pattern MOD_ID_LINE = Pattern.compile("modId\\s*=\\s*\"([^\"]+)\"");
    private static final Pattern VERSION_RANGE_LINE = Pattern.compile("versionRange\\s*=\\s*\"([^\"]+)\"");
    private static final Pattern MIN_VERSION_PATTERN = Pattern.compile("[\\[(]\\s*([0-9]+(?:\\.[0-9]+)*)\\s*,");

    private RunWorkspacePreparer() {}

    public static Path prepare(
            CompatSuiteSpec spec,
            Path runsDir,
            Path harnessJar,
            List<ModResolver.ResolvedMod> resolvedMods,
            boolean headlessOverride,
            String activeNeoVersion
    ) throws IOException {
        return prepare(spec, runsDir, harnessJar, resolvedMods, headlessOverride, activeNeoVersion, List.of());
    }

    public static Path prepare(
            CompatSuiteSpec spec,
            Path runsDir,
            Path harnessJar,
            List<ModResolver.ResolvedMod> resolvedMods,
            boolean headlessOverride,
            String activeNeoVersion,
            Path defaultFabricApiJar
    ) throws IOException {
        List<Path> apiList = defaultFabricApiJar != null ? List.of(defaultFabricApiJar) : List.of();
        return prepare(spec, runsDir, harnessJar, resolvedMods, headlessOverride, activeNeoVersion, apiList);
    }

    public static Path prepare(
            CompatSuiteSpec spec,
            Path runsDir,
            Path harnessJar,
            List<ModResolver.ResolvedMod> resolvedMods,
            boolean headlessOverride,
            String activeNeoVersion,
            List<Path> defaultFabricApiJars
    ) throws IOException {
        Path runDir = runsDir.resolve(spec.id);
        Path modsDir = runDir.resolve("mods");
        Path configDir = runDir.resolve("config");
        Path outDir = runDir.resolve("compat-out");

        Files.createDirectories(modsDir);
        Files.createDirectories(configDir);
        Files.createDirectories(outDir);

        cleanDirectoryJars(modsDir);
        Files.deleteIfExists(outDir.resolve("report.json"));
        Files.deleteIfExists(outDir.resolve("junit.xml"));
        Files.deleteIfExists(outDir.resolve("hang.txt"));

        // Pre-flight check: verify downloaded mod JARs do not require a newer NeoForge/Forge than active runtime
        if (activeNeoVersion != null && !activeNeoVersion.isBlank()) {
            if ("neoforge".equalsIgnoreCase(spec.loader)) {
                List<String> mismatches = checkLoaderVersionConstraints(
                        resolvedMods, activeNeoVersion, "META-INF/neoforge.mods.toml", "neoforge");
                if (!mismatches.isEmpty()) {
                    throw new IllegalStateException("Pre-flight NeoForge version mismatch for suite '" + spec.id
                            + "' (active neoforge=" + activeNeoVersion + "):\n  - "
                            + String.join("\n  - ", mismatches));
                }
            } else if ("forge".equalsIgnoreCase(spec.loader)) {
                List<String> mismatches = checkLoaderVersionConstraints(
                        resolvedMods, activeNeoVersion, "META-INF/mods.toml", "forge");
                if (!mismatches.isEmpty()) {
                    throw new IllegalStateException("Pre-flight Forge version mismatch for suite '" + spec.id
                            + "' (active forge=" + activeNeoVersion + "):\n  - "
                            + String.join("\n  - ", mismatches));
                }
            }
        }

        boolean hasFabricApi = false;
        for (ModResolver.ResolvedMod mod : resolvedMods) {
            Files.copy(mod.localJar(), modsDir.resolve(mod.fileName()), StandardCopyOption.REPLACE_EXISTING);
            String fn = mod.fileName().toLowerCase();
            if (fn.startsWith("fabric-api-") || fn.contains("fabric-api+") || fn.equals("fabric-api.jar")) {
                hasFabricApi = true;
            }
        }
        if ("fabric".equalsIgnoreCase(spec.loader) && !hasFabricApi && defaultFabricApiJars != null) {
            for (Path apiJar : defaultFabricApiJars) {
                if (apiJar != null && Files.isRegularFile(apiJar)) {
                    Files.copy(apiJar, modsDir.resolve(apiJar.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        if (harnessJar != null && Files.isRegularFile(harnessJar)) {
            Files.copy(harnessJar, modsDir.resolve(harnessJar.getFileName()), StandardCopyOption.REPLACE_EXISTING);
        }

        spec.environment.headless = headlessOverride;
        boolean writeFml = "neoforge".equalsIgnoreCase(spec.loader)
                || ("forge".equalsIgnoreCase(spec.loader) && spec.mcVersion != null && spec.mcVersion.startsWith("1.20"));
        if (writeFml) {
            writeFmlConfig(configDir.resolve("fml.toml"), headlessOverride);
        }
        writeOptionsTxt(runDir.resolve("options.txt"), spec);
        if (spec.environment.files != null) {
            for (var entry : spec.environment.files.entrySet()) {
                Path target = runDir.resolve(entry.getKey()).normalize();
                if (!target.startsWith(runDir.normalize())) {
                    throw new IllegalArgumentException("Suite file path escapes runDir: " + entry.getKey());
                }
                if (target.getParent() != null) {
                    Files.createDirectories(target.getParent());
                }
                String fileContent = entry.getValue();
                if ("options.txt".equals(entry.getKey())
                        && System.getProperty("os.name", "").toLowerCase().contains("linux")) {
                    fileContent = adjustLinuxGuiScale(fileContent);
                }
                Files.writeString(target, fileContent, StandardCharsets.UTF_8);
            }
        }

        Path resolvedSpecFile = runDir.resolve("jech-compat-suite.json");
        Files.writeString(resolvedSpecFile, SpecLoader.toJson(spec), StandardCharsets.UTF_8);
        return runDir;
    }

    private static List<String> checkLoaderVersionConstraints(
            List<ModResolver.ResolvedMod> mods,
            String activeLoaderVersion,
            String tomlEntryPath,
            String loaderModId
    ) {
        List<String> errors = new ArrayList<>();
        for (ModResolver.ResolvedMod mod : mods) {
            try (ZipFile zip = new ZipFile(mod.localJar().toFile())) {
                ZipEntry entry = zip.getEntry(tomlEntryPath);
                if (entry == null) continue;
                String toml;
                try (InputStream in = zip.getInputStream(entry)) {
                    toml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
                Matcher block = MOD_DEP_BLOCK.matcher(toml);
                while (block.find()) {
                    String owner = block.group(1).trim();
                    String body = block.group(2);
                    Matcher idM = MOD_ID_LINE.matcher(body);
                    if (!idM.find() || !loaderModId.equalsIgnoreCase(idM.group(1).trim())) {
                        continue;
                    }
                    Matcher vrM = VERSION_RANGE_LINE.matcher(body);
                    if (!vrM.find()) continue;
                    String range = vrM.group(1).trim();
                    Matcher minM = MIN_VERSION_PATTERN.matcher(range);
                    if (minM.find()) {
                        String minVer = minM.group(1);
                        if (compareSemver(activeLoaderVersion, minVer) < 0) {
                            errors.add("Mod '" + owner + "' (" + mod.fileName() + ") requires " + loaderModId + " >= "
                                    + minVer + " (range=" + range + "), but active runtime is " + activeLoaderVersion);
                        }
                    }
                }
            } catch (IOException ignored) {
                // Ignore non-standard archives
            }
        }
        return errors;
    }

    static int compareSemver(String a, String b) {
        String[] pa = a.split("[^0-9]+");
        String[] pb = b.split("[^0-9]+");
        int len = Math.max(pa.length, pb.length);
        for (int i = 0; i < len; i++) {
            int va = (i < pa.length && !pa[i].isEmpty()) ? Integer.parseInt(pa[i]) : 0;
            int vb = (i < pb.length && !pb[i].isEmpty()) ? Integer.parseInt(pb[i]) : 0;
            if (va != vb) return Integer.compare(va, vb);
        }
        return 0;
    }

    private static void cleanDirectoryJars(Path dir) throws IOException {
        try (var stream = Files.list(dir)) {
            for (Path p : stream.toList()) {
                if (Files.isRegularFile(p) && p.getFileName().toString().endsWith(".jar")) {
                    Files.deleteIfExists(p);
                }
            }
        }
    }

    private static void writeFmlConfig(Path fmlToml, boolean headless) throws IOException {
        String content = """
                # Managed by jech-compat-harness
                earlyWindowControl = %s
                disableOptimizedDFU = true
                """.formatted(!headless);
        Files.writeString(fmlToml, content, StandardCharsets.UTF_8);
    }

    private static void writeOptionsTxt(Path optionsTxt, CompatSuiteSpec spec) throws IOException {
        String lang = spec.environment.language != null ? spec.environment.language : "zh_cn";
        int guiScale = spec.environment.guiScale > 0 ? spec.environment.guiScale : 2;
        // On macOS Retina (2x framebuffer: 1708x960), guiScale=2 yields 854x480 logical GUI coords.
        // On 1x Linux Xvfb (854x480 framebuffer), halve guiScale (2 -> 1) to match the exact 854x480 GUI layout.
        if (System.getProperty("os.name", "").toLowerCase().contains("linux")) {
            guiScale = Math.max(1, guiScale / 2);
        }
        String content = """
                lang:%s
                guiScale:%d
                advancedItemTooltips:true
                pauseOnLostFocus:false
                tutorialStep:none
                onboardAccessibility:false
                skipMultiplayerWarning:true
                renderDistance:4
                simulationDistance:5
                soundCategory_master:0.0
                maxFps:60
                """.formatted(lang, guiScale);
        Files.writeString(optionsTxt, content, StandardCharsets.UTF_8);
    }

    private static String adjustLinuxGuiScale(String optionsContent) {
        Matcher m = Pattern.compile("(?m)^guiScale:(\\d+)$").matcher(optionsContent);
        if (!m.find()) {
            return optionsContent;
        }
        int orig = Integer.parseInt(m.group(1));
        int adjusted = orig > 0 ? Math.max(1, orig / 2) : orig;
        return m.replaceFirst("guiScale:" + adjusted);
    }
}
