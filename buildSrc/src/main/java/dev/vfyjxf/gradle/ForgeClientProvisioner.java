package dev.vfyjxf.gradle;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.gradle.api.GradleException;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Provisions a cached production-SRG Forge client (1.16.5 - 1.20.1) from the official
 * Forge installer artifact and exports a {@code compat-launch-spec.json} for {@code SuiteMatrixRunner}.
 */
public final class ForgeClientProvisioner {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String MOJANG_MANIFEST_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
    private static final String MOJANG_RESOURCES_URL = "https://resources.download.minecraft.net/";

    private ForgeClientProvisioner() {}

    /**
     * Child-JVM entrypoint invoked by {@link #runForgeInstaller} so {@code ClientInstall}
     * loads {@code /install_profile.json} from the installer JAR in a clean classloader with proxy flags.
     */
    public static void main(String[] args) throws Exception {
        if (args.length >= 3 && "--run-installer".equals(args[0])) {
            File targetDir = new File(args[1]);
            File installerJar = new File(args[2]);
            Class<?> utilClass = Class.forName("net.minecraftforge.installer.json.Util");
            Method loadProfile = utilClass.getMethod("loadInstallProfile");
            Object profile = loadProfile.invoke(null);

            Class<?> callbackClass = Class.forName("net.minecraftforge.installer.actions.ProgressCallback");
            Object toStdOut = callbackClass.getField("TO_STD_OUT").get(null);

            Class<?> installV1Class = Class.forName("net.minecraftforge.installer.json.InstallV1");
            Class<?> clientInstallClass = Class.forName("net.minecraftforge.installer.actions.ClientInstall");
            Constructor<?> ctor = clientInstallClass.getConstructor(installV1Class, callbackClass);
            Object action = ctor.newInstance(profile, toStdOut);
            Method runMethod = clientInstallClass.getMethod("run", File.class, File.class);
            Object ok = runMethod.invoke(action, targetDir, installerJar);
            if (!Boolean.TRUE.equals(ok)) {
                System.err.println("[ForgeClientProvisioner] Forge ClientInstall returned false");
                System.exit(2);
            }
            System.exit(0);
        }
        throw new IllegalArgumentException("Unexpected arguments");
    }

    public static Map<String, String> ensureAssetsForMc(String mcVersion, File gradleUserHome) {
        try {
            Path home = Paths.get(System.getProperty("user.home"));
            Path baseDir = home.resolve(".jech-compat").resolve("mc-meta").resolve(mcVersion);
            Path vanillaJsonPath = ensureVanillaVersionJson(baseDir, mcVersion, gradleUserHome.toPath());
            JsonObject vanillaJson = JsonParser.parseString(Files.readString(vanillaJsonPath, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject assetIndexObj = vanillaJson.getAsJsonObject("assetIndex");
            String assetIndexId = assetIndexObj.get("id").getAsString();
            String assetIndexUrl = assetIndexObj.get("url").getAsString();
            Path assetsDir = ensureAssets(gradleUserHome.toPath(), home.resolve(".jech-compat").resolve("assets"), assetIndexId, assetIndexUrl);
            Map<String, String> result = new LinkedHashMap<>();
            result.put("assetsDir", assetsDir.toAbsolutePath().toString());
            result.put("assetIndex", assetIndexId);
            return result;
        } catch (Exception e) {
            if (e instanceof GradleException) throw (GradleException) e;
            throw new GradleException("Failed to ensure assets for MC " + mcVersion, e);
        }
    }

    public static void exportLaunchSpec(
            String mcVersion,
            String forgeVersion,
            File installerJar,
            File gradleUserHome,
            String javaExecutable,
            File harnessModJar,
            List<File> lwjglOverrideJars,
            File outFile
    ) {
        try {
            Path home = Paths.get(System.getProperty("user.home"));
            Path baseDir = home.resolve(".jech-compat").resolve("forge-client").resolve(mcVersion + "-" + forgeVersion);
            String versionName = mcVersion + "-forge-" + forgeVersion;
            Path forgeJsonPath = baseDir.resolve("versions").resolve(versionName).resolve(versionName + ".json");
            Path markerPath = baseDir.resolve(".provisioned-v2");

            Files.createDirectories(baseDir);

            Path resolvedInstaller;
            if (installerJar != null && installerJar.isFile()) {
                resolvedInstaller = installerJar.toPath();
            } else {
                resolvedInstaller = baseDir.resolve("forge-" + mcVersion + "-" + forgeVersion + "-installer.jar");
                if (!Files.isRegularFile(resolvedInstaller)) {
                    String instUrl = "https://maven.minecraftforge.net/net/minecraftforge/forge/"
                            + mcVersion + "-" + forgeVersion + "/forge-" + mcVersion + "-" + forgeVersion + "-installer.jar";
                    downloadToFile(instUrl, resolvedInstaller, null);
                }
            }

            // 1. Pre-seed vanilla client JAR, version JSON, and all Forge installer libraries using Gradle cache + explicit proxy
            Path librariesDir = baseDir.resolve("libraries");
            Path nativesDir = baseDir.resolve("natives");
            Files.createDirectories(librariesDir);
            Files.createDirectories(nativesDir);

            ensureVanillaVersionJson(baseDir, mcVersion, gradleUserHome.toPath());
            preseedVanillaClientJar(baseDir, mcVersion, gradleUserHome.toPath());
            if (!Files.isRegularFile(markerPath) || !Files.isRegularFile(forgeJsonPath)) {
                preseedInstallerLibraries(resolvedInstaller, librariesDir, gradleUserHome.toPath());
                ensureLauncherProfiles(baseDir);
                runForgeInstaller(resolvedInstaller, baseDir);
                if (!Files.isRegularFile(forgeJsonPath)) {
                    throw new GradleException("Forge ClientInstall completed but missing version JSON: " + forgeJsonPath);
                }
            }

            // 2. Parse vanilla <mcVersion>.json and Forge version JSON
            Path vanillaJsonPath = ensureVanillaVersionJson(baseDir, mcVersion, gradleUserHome.toPath());
            JsonObject vanillaJson = JsonParser.parseString(Files.readString(vanillaJsonPath, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject forgeJson = JsonParser.parseString(Files.readString(forgeJsonPath, StandardCharsets.UTF_8)).getAsJsonObject();

            // 3. Download missing vanilla libraries & extract natives (reusing Gradle modules-2 cache when present)
            boolean overrideLwjgl = lwjglOverrideJars != null && !lwjglOverrideJars.isEmpty();

            if (!Files.isRegularFile(markerPath)) {
                downloadVanillaLibrariesAndNatives(vanillaJson, librariesDir, nativesDir, overrideLwjgl, gradleUserHome.toPath());
                Files.writeString(markerPath, versionName + "\n", StandardCharsets.UTF_8);
            }

            // 4. Resolve or download assets (reusing Gradle caches when zh_cn.json is already present)
            JsonObject assetIndexObj = vanillaJson.getAsJsonObject("assetIndex");
            String assetIndexId = assetIndexObj.get("id").getAsString();
            String assetIndexUrl = assetIndexObj.get("url").getAsString();
            Path assetsDir = ensureAssets(gradleUserHome.toPath(), home.resolve(".jech-compat").resolve("assets"), assetIndexId, assetIndexUrl);

            // 5. Build deduplicated production classpath (Forge libraries take precedence over vanilla)
            Map<String, String> coordToPath = new LinkedHashMap<>();
            collectLibraries(forgeJson, librariesDir, overrideLwjgl, coordToPath, true);
            collectLibraries(vanillaJson, librariesDir, overrideLwjgl, coordToPath, false);

            Set<String> classpath = new LinkedHashSet<>(coordToPath.values());
            if (overrideLwjgl) {
                for (File jar : lwjglOverrideJars) {
                    if (jar != null && jar.isFile()) {
                        classpath.add(jar.getAbsolutePath());
                    }
                }
            }

            // 6. Build JVM args from Forge version.json
            List<String> jvmArgs = new ArrayList<>();
            jvmArgs.add("-Xmx2G");
            jvmArgs.add("-Djava.library.path=" + nativesDir.toAbsolutePath());

            Map<String, String> tokens = new LinkedHashMap<>();
            tokens.put("${library_directory}", librariesDir.toAbsolutePath().toString());
            tokens.put("${classpath_separator}", File.pathSeparator);
            tokens.put("${version_name}", versionName);
            tokens.put("${natives_directory}", nativesDir.toAbsolutePath().toString());

            if (forgeJson.has("arguments") && forgeJson.getAsJsonObject("arguments").has("jvm")) {
                for (JsonElement elem : forgeJson.getAsJsonObject("arguments").getAsJsonArray("jvm")) {
                    if (elem.isJsonPrimitive()) {
                        jvmArgs.add(substituteTokens(elem.getAsString(), tokens));
                    }
                }
            }
            if (isMac()) {
                jvmArgs.add("-XstartOnFirstThread");
            }

            // 7. Build program args (vanilla base + Forge game args)
            List<String> programArgs = new ArrayList<>();
            programArgs.add("--username");
            programArgs.add("JechCompat");
            programArgs.add("--version");
            programArgs.add(versionName);
            programArgs.add("--assetsDir");
            programArgs.add(assetsDir.toAbsolutePath().toString());
            programArgs.add("--assetIndex");
            programArgs.add(assetIndexId);
            programArgs.add("--uuid");
            programArgs.add("00000000000000000000000000000000");
            programArgs.add("--accessToken");
            programArgs.add("0");
            programArgs.add("--userType");
            programArgs.add("legacy");
            programArgs.add("--versionType");
            programArgs.add("release");

            if (forgeJson.has("arguments") && forgeJson.getAsJsonObject("arguments").has("game")) {
                for (JsonElement elem : forgeJson.getAsJsonObject("arguments").getAsJsonArray("game")) {
                    if (elem.isJsonPrimitive()) {
                        programArgs.add(substituteTokens(elem.getAsString(), tokens));
                    }
                }
            }

            // 8. Emit compat-launch-spec.json
            Map<String, Object> spec = new LinkedHashMap<>();
            spec.put("loader", "forge");
            spec.put("javaExecutable", javaExecutable);
            spec.put("mainClass", forgeJson.get("mainClass").getAsString());
            spec.put("classpath", new ArrayList<>(classpath));
            spec.put("jvmArgs", jvmArgs);
            spec.put("programArgs", programArgs);
            spec.put("harnessModJar", harnessModJar.getAbsolutePath());

            Files.createDirectories(outFile.toPath().getParent());
            Files.writeString(outFile.toPath(), GSON.toJson(spec), StandardCharsets.UTF_8);
        } catch (Exception e) {
            if (e instanceof GradleException) throw (GradleException) e;
            throw new GradleException("Failed to provision production Forge client " + mcVersion + "-" + forgeVersion, e);
        }
    }

    private static void ensureLauncherProfiles(Path baseDir) throws IOException {
        Path profiles = baseDir.resolve("launcher_profiles.json");
        if (!Files.isRegularFile(profiles)) {
            Files.writeString(profiles, "{\"profiles\":{}}\n", StandardCharsets.UTF_8);
        }
    }

    private static void runForgeInstaller(Path installerJar, Path baseDir) throws Exception {
        Path buildSrcCode = Paths.get(ForgeInstallerBridge.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        String currentJava = Paths.get(System.getProperty("java.home"), "bin", isWindows() ? "java.exe" : "java").toString();

        List<String> cmd = new ArrayList<>();
        cmd.add(currentJava);
        cmd.add("-Djava.awt.headless=true");
        Map<String, String> proxyProps = new LinkedHashMap<>(ForgeGradleProxyPlugin.collectProxyProperties());
        if (proxyProps.containsKey("https.proxyHost") || proxyProps.containsKey("http.proxyHost")) {
            proxyProps.remove("socksProxyHost");
            proxyProps.remove("socksProxyPort");
            proxyProps.remove("socksProxyVersion");
            proxyProps.remove("java.net.useSystemProxies");
        }
        for (Map.Entry<String, String> entry : proxyProps.entrySet()) {
            cmd.add("-D" + entry.getKey() + "=" + entry.getValue());
        }
        cmd.add("-cp");
        cmd.add(installerJar.toAbsolutePath() + File.pathSeparator + buildSrcCode.toAbsolutePath());
        cmd.add(ForgeInstallerBridge.class.getName());
        cmd.add(baseDir.toAbsolutePath().toString());
        cmd.add(installerJar.toAbsolutePath().toString());

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(baseDir.toFile());
        pb.redirectErrorStream(true);
        Process proc = pb.start();
        String output;
        try (InputStream in = proc.getInputStream()) {
            output = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        int exit = proc.waitFor();
        if (exit != 0) {
            String tail = output.length() > 3000 ? output.substring(output.length() - 3000) : output;
            throw new GradleException("Forge ClientInstall failed with exit code " + exit
                    + " for " + installerJar.getFileName() + ":\n" + tail);
        }
    }

    private static void preseedInstallerLibraries(Path installerJar, Path librariesDir, Path gradleUserHome) throws Exception {
        Path gradleModules = gradleUserHome.resolve("caches/modules-2/files-2.1");
        List<Callable<Void>> tasks = new ArrayList<>();
        Set<String> seenPaths = new LinkedHashSet<>();

        try (JarFile jf = new JarFile(installerJar.toFile())) {
            for (String entryName : List.of("install_profile.json", "version.json")) {
                JarEntry je = jf.getJarEntry(entryName);
                if (je == null) continue;
                String jsonStr;
                try (InputStream in = jf.getInputStream(je)) {
                    jsonStr = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
                JsonObject obj = JsonParser.parseString(jsonStr).getAsJsonObject();
                if (!obj.has("libraries")) continue;
                for (JsonElement elem : obj.getAsJsonArray("libraries")) {
                    JsonObject lib = elem.getAsJsonObject();
                    if (!lib.has("downloads")) continue;
                    JsonObject downloads = lib.getAsJsonObject("downloads");
                    if (!downloads.has("artifact")) continue;
                    JsonObject art = downloads.getAsJsonObject("artifact");
                    String relPath = art.has("path") ? art.get("path").getAsString() : "";
                    String url = art.has("url") ? art.get("url").getAsString() : "";
                    String sha1 = art.has("sha1") ? art.get("sha1").getAsString() : null;
                    String coord = lib.has("name") ? lib.get("name").getAsString() : "";
                    if (relPath.isEmpty() || !seenPaths.add(relPath)) continue;

                    Path dest = librariesDir.resolve(relPath);
                    if (isValidFile(dest, sha1)) continue;

                    // Try copying from installer's embedded maven/ first
                    JarEntry embedded = jf.getJarEntry("maven/" + relPath);
                    if (embedded != null) {
                        Files.createDirectories(dest.getParent());
                        try (InputStream ein = jf.getInputStream(embedded)) {
                            Files.copy(ein, dest, StandardCopyOption.REPLACE_EXISTING);
                        }
                        continue;
                    }

                    // Next try local Gradle modules-2 cache
                    tryCopyFromGradleCache(gradleModules, coord, dest, sha1);
                    if (isValidFile(dest, sha1)) continue;

                    if (!url.isEmpty()) {
                        tasks.add(() -> {
                            downloadToFile(url, dest, sha1);
                            return null;
                        });
                    }
                }
            }
        }

        if (!tasks.isEmpty()) {
            ExecutorService pool = Executors.newFixedThreadPool(8);
            try {
                List<Future<Void>> futures = pool.invokeAll(tasks);
                for (Future<Void> f : futures) {
                    f.get();
                }
            } finally {
                pool.shutdownNow();
            }
        }
    }

    private static void preseedVanillaClientJar(Path baseDir, String mcVersion, Path gradleUserHome) throws IOException {
        Path target = baseDir.resolve("versions").resolve(mcVersion).resolve(mcVersion + ".jar");
        if (Files.isRegularFile(target) && Files.size(target) > 1_000_000L) {
            return;
        }
        Files.createDirectories(target.getParent());
        List<Path> candidates = List.of(
                gradleUserHome.resolve("caches/neoformruntime/artifacts/minecraft_" + mcVersion + "_client.jar"),
                gradleUserHome.resolve("caches/fabric-loom/" + mcVersion + "/minecraft-client.jar"),
                gradleUserHome.resolve("caches/minecraftforge/forgegradle/mavenizer/caches/minecraft_tasks/" + mcVersion + "/client.jar")
        );
        for (Path cand : candidates) {
            if (Files.isRegularFile(cand) && Files.size(cand) > 1_000_000L) {
                Files.copy(cand, target, StandardCopyOption.REPLACE_EXISTING);
                return;
            }
        }
    }

    private static Path ensureVanillaVersionJson(Path baseDir, String mcVersion, Path gradleUserHome) throws IOException {
        Path target = baseDir.resolve("versions").resolve(mcVersion).resolve(mcVersion + ".json");
        if (Files.isRegularFile(target)) {
            return target;
        }
        Files.createDirectories(target.getParent());

        List<Path> candidates = List.of(
                gradleUserHome.resolve("caches/neoformruntime/artifacts/minecraft_" + mcVersion + "_version_manifest.json"),
                gradleUserHome.resolve("caches/fabric-loom/" + mcVersion + "/version.json")
        );
        for (Path cand : candidates) {
            if (Files.isRegularFile(cand)) {
                Files.copy(cand, target, StandardCopyOption.REPLACE_EXISTING);
                return target;
            }
        }

        String manifestStr = downloadString(MOJANG_MANIFEST_URL);
        JsonObject manifest = JsonParser.parseString(manifestStr).getAsJsonObject();
        for (JsonElement elem : manifest.getAsJsonArray("versions")) {
            JsonObject v = elem.getAsJsonObject();
            if (mcVersion.equals(v.get("id").getAsString())) {
                String vUrl = v.get("url").getAsString();
                downloadToFile(vUrl, target, null);
                return target;
            }
        }
        throw new IOException("Could not find MC version " + mcVersion + " in Mojang version manifest");
    }

    private static void downloadVanillaLibrariesAndNatives(
            JsonObject vanillaJson,
            Path librariesDir,
            Path nativesDir,
            boolean overrideLwjgl,
            Path gradleUserHome
    ) throws Exception {
        String osKey = currentMojangOs();
        String archBits = System.getProperty("os.arch", "64").contains("64") ? "64" : "32";
        Path gradleModules = gradleUserHome.resolve("caches/modules-2/files-2.1");

        List<Callable<Void>> tasks = new ArrayList<>();
        List<Path> nativeJarsToExtract = new ArrayList<>();

        for (JsonElement elem : vanillaJson.getAsJsonArray("libraries")) {
            JsonObject lib = elem.getAsJsonObject();
            if (!isLibraryAllowed(lib, osKey)) {
                continue;
            }
            String name = lib.has("name") ? lib.get("name").getAsString() : "";
            if (overrideLwjgl && name.startsWith("org.lwjgl:")) {
                continue;
            }
            if (!lib.has("downloads")) continue;
            JsonObject downloads = lib.getAsJsonObject("downloads");

            if (downloads.has("artifact")) {
                JsonObject art = downloads.getAsJsonObject("artifact");
                String relPath = art.get("path").getAsString();
                String url = art.get("url").getAsString();
                String sha1 = art.has("sha1") ? art.get("sha1").getAsString() : null;
                Path dest = librariesDir.resolve(relPath);
                if (!isValidFile(dest, sha1)) {
                    tryCopyFromGradleCache(gradleModules, name, dest, sha1);
                }
                if (!url.isEmpty() && !isValidFile(dest, sha1)) {
                    tasks.add(() -> {
                        downloadToFile(url, dest, sha1);
                        return null;
                    });
                }
            }

            if (lib.has("natives") && downloads.has("classifiers")) {
                JsonObject natives = lib.getAsJsonObject("natives");
                if (natives.has(osKey)) {
                    String classifier = natives.get(osKey).getAsString().replace("${arch}", archBits);
                    JsonObject classifiers = downloads.getAsJsonObject("classifiers");
                    if (classifiers.has(classifier)) {
                        JsonObject natArt = classifiers.getAsJsonObject(classifier);
                        String relPath = natArt.get("path").getAsString();
                        String url = natArt.get("url").getAsString();
                        String sha1 = natArt.has("sha1") ? natArt.get("sha1").getAsString() : null;
                        Path dest = librariesDir.resolve(relPath);
                        synchronized (nativeJarsToExtract) {
                            nativeJarsToExtract.add(dest);
                        }
                        if (!url.isEmpty() && !isValidFile(dest, sha1)) {
                            tasks.add(() -> {
                                downloadToFile(url, dest, sha1);
                                return null;
                            });
                        }
                    }
                }
            }
        }

        if (!tasks.isEmpty()) {
            ExecutorService pool = Executors.newFixedThreadPool(8);
            try {
                List<Future<Void>> futures = pool.invokeAll(tasks);
                for (Future<Void> f : futures) {
                    f.get();
                }
            } finally {
                pool.shutdownNow();
            }
        }

        for (Path nativeJar : nativeJarsToExtract) {
            if (Files.isRegularFile(nativeJar)) {
                extractNatives(nativeJar, nativesDir);
            }
        }
    }

    private static void tryCopyFromGradleCache(Path gradleModules, String coord, Path dest, String expectedSha1) {
        try {
            if (coord == null || coord.isEmpty() || !Files.isDirectory(gradleModules)) return;
            String clean = coord.contains("@") ? coord.substring(0, coord.indexOf('@')) : coord;
            String[] parts = clean.split(":");
            if (parts.length < 3) return;
            Path verDir = gradleModules.resolve(parts[0]).resolve(parts[1]).resolve(parts[2]);
            if (!Files.isDirectory(verDir)) return;
            String targetFileName = dest.getFileName().toString();
            try (var hashes = Files.list(verDir)) {
                for (Path hashDir : hashes.toList()) {
                    Path candidate = hashDir.resolve(targetFileName);
                    if (Files.isRegularFile(candidate) && isValidFile(candidate, expectedSha1)) {
                        Files.createDirectories(dest.getParent());
                        Files.copy(candidate, dest, StandardCopyOption.REPLACE_EXISTING);
                        return;
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static void extractNatives(Path jarPath, Path nativesDir) throws IOException {
        try (JarFile jf = new JarFile(jarPath.toFile())) {
            Enumeration<JarEntry> entries = jf.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (entry.isDirectory() || name.startsWith("META-INF/") || name.endsWith(".git") || name.endsWith(".sha1")) {
                    continue;
                }
                Path out = nativesDir.resolve(name).normalize();
                if (!out.startsWith(nativesDir.normalize())) continue;
                Files.createDirectories(out.getParent());
                try (InputStream in = jf.getInputStream(entry)) {
                    Files.copy(in, out, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private static Path ensureAssets(
            Path gradleUserHome,
            Path fallbackAssetsDir,
            String assetIndexId,
            String assetIndexUrl
    ) throws Exception {
        List<Path> candidates = List.of(
                gradleUserHome.resolve("caches/neoformruntime/assets"),
                gradleUserHome.resolve("caches/fabric-loom/assets"),
                fallbackAssetsDir
        );
        for (Path dir : candidates) {
            Path idxFile = dir.resolve("indexes").resolve(assetIndexId + ".json");
            if (Files.isRegularFile(idxFile) && hasEssentialLangAsset(dir, idxFile)) {
                return dir;
            }
        }

        Path idxFile = fallbackAssetsDir.resolve("indexes").resolve(assetIndexId + ".json");
        if (!Files.isRegularFile(idxFile)) {
            downloadToFile(assetIndexUrl, idxFile, null);
        }
        JsonObject idxJson = JsonParser.parseString(Files.readString(idxFile, StandardCharsets.UTF_8)).getAsJsonObject();
        JsonObject objects = idxJson.getAsJsonObject("objects");

        List<Callable<Void>> tasks = new ArrayList<>();
        for (Map.Entry<String, JsonElement> entry : objects.entrySet()) {
            String key = entry.getKey();
            // Skip audio files for headless muted runs; keep all lang, fonts, icons, shaders, textures
            if (key.startsWith("minecraft/sounds/") || key.endsWith(".ogg")) {
                continue;
            }
            String hash = entry.getValue().getAsJsonObject().get("hash").getAsString();
            String prefix = hash.substring(0, 2);
            Path objPath = fallbackAssetsDir.resolve("objects").resolve(prefix).resolve(hash);
            if (!Files.isRegularFile(objPath)) {
                String url = MOJANG_RESOURCES_URL + prefix + "/" + hash;
                tasks.add(() -> {
                    downloadToFile(url, objPath, hash);
                    return null;
                });
            }
        }
        if (!tasks.isEmpty()) {
            ExecutorService pool = Executors.newFixedThreadPool(12);
            try {
                List<Future<Void>> futures = pool.invokeAll(tasks);
                for (Future<Void> f : futures) {
                    f.get();
                }
            } finally {
                pool.shutdownNow();
            }
        }
        return fallbackAssetsDir;
    }

    private static boolean hasEssentialLangAsset(Path assetsDir, Path idxFile) {
        try {
            JsonObject idxJson = JsonParser.parseString(Files.readString(idxFile, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject objects = idxJson.getAsJsonObject("objects");
            if (objects == null || !objects.has("minecraft/lang/zh_cn.json")) {
                return true;
            }
            String hash = objects.getAsJsonObject("minecraft/lang/zh_cn.json").get("hash").getAsString();
            Path obj = assetsDir.resolve("objects").resolve(hash.substring(0, 2)).resolve(hash);
            return Files.isRegularFile(obj);
        } catch (Exception ignored) {
            return false;
        }
    }

    private static void collectLibraries(
            JsonObject versionJson,
            Path librariesDir,
            boolean overrideLwjgl,
            Map<String, String> coordToPath,
            boolean overwriteExisting
    ) {
        if (!versionJson.has("libraries")) return;
        String osKey = currentMojangOs();
        for (JsonElement elem : versionJson.getAsJsonArray("libraries")) {
            JsonObject lib = elem.getAsJsonObject();
            if (!isLibraryAllowed(lib, osKey)) {
                continue;
            }
            String name = lib.has("name") ? lib.get("name").getAsString() : "";
            if (overrideLwjgl && name.startsWith("org.lwjgl:")) {
                continue;
            }
            Path resolved = resolveLibraryPath(lib, librariesDir);
            if (resolved == null || !Files.isRegularFile(resolved)) {
                continue;
            }
            String key = artifactKey(name);
            if (overwriteExisting || !coordToPath.containsKey(key)) {
                coordToPath.put(key, resolved.toAbsolutePath().toString());
            }
        }
    }

    private static Path resolveLibraryPath(JsonObject lib, Path librariesDir) {
        if (lib.has("downloads")) {
            JsonObject dl = lib.getAsJsonObject("downloads");
            if (dl.has("artifact") && dl.getAsJsonObject("artifact").has("path")) {
                return librariesDir.resolve(dl.getAsJsonObject("artifact").get("path").getAsString());
            }
        }
        if (lib.has("name")) {
            return mavenCoordToPath(librariesDir, lib.get("name").getAsString());
        }
        return null;
    }

    private static Path mavenCoordToPath(Path librariesDir, String coord) {
        String ext = "jar";
        int at = coord.indexOf('@');
        if (at >= 0) {
            ext = coord.substring(at + 1);
            coord = coord.substring(0, at);
        }
        String[] parts = coord.split(":");
        if (parts.length < 3) return null;
        String groupPath = parts[0].replace('.', '/');
        String artifact = parts[1];
        String version = parts[2];
        String classifier = parts.length >= 4 ? ("-" + parts[3]) : "";
        return librariesDir.resolve(groupPath + "/" + artifact + "/" + version + "/" + artifact + "-" + version + classifier + "." + ext);
    }

    private static String artifactKey(String coord) {
        int at = coord.indexOf('@');
        String clean = at >= 0 ? coord.substring(0, at) : coord;
        String[] parts = clean.split(":");
        if (parts.length >= 4) {
            return parts[0] + ":" + parts[1] + ":" + parts[3];
        }
        if (parts.length >= 2) {
            return parts[0] + ":" + parts[1];
        }
        return clean;
    }

    private static boolean isLibraryAllowed(JsonObject lib, String osKey) {
        if (!lib.has("rules")) return true;
        boolean allowed = false;
        for (JsonElement elem : lib.getAsJsonArray("rules")) {
            JsonObject rule = elem.getAsJsonObject();
            boolean applies = true;
            if (rule.has("os")) {
                JsonObject os = rule.getAsJsonObject("os");
                if (os.has("name") && !osKey.equals(os.get("name").getAsString())) {
                    applies = false;
                }
            }
            if (applies) {
                allowed = "allow".equals(rule.get("action").getAsString());
            }
        }
        return allowed;
    }

    private static String substituteTokens(String input, Map<String, String> tokens) {
        String out = input;
        for (Map.Entry<String, String> e : tokens.entrySet()) {
            out = out.replace(e.getKey(), e.getValue());
        }
        return out;
    }

    private static String currentMojangOs() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("mac") || os.contains("darwin")) return "osx";
        if (os.contains("win")) return "windows";
        return "linux";
    }

    private static boolean isMac() {
        return "osx".equals(currentMojangOs());
    }

    private static boolean isWindows() {
        return "windows".equals(currentMojangOs());
    }

    private static boolean isValidFile(Path file, String expectedSha1) {
        if (!Files.isRegularFile(file)) return false;
        if (expectedSha1 == null || expectedSha1.isEmpty()) return true;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            try (InputStream in = Files.newInputStream(file)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    md.update(buf, 0, n);
                }
            }
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) {
                sb.append(String.format("%02x", b));
            }
            return expectedSha1.equalsIgnoreCase(sb.toString());
        } catch (Exception ignored) {
            return false;
        }
    }

    private static String downloadString(String urlStr) throws IOException {
        IOException last = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                HttpURLConnection conn = openConnection(urlStr);
                try (InputStream in = conn.getInputStream()) {
                    return new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            } catch (IOException e) {
                last = e;
            }
        }
        throw last;
    }

    private static void downloadToFile(String urlStr, Path dest, String expectedSha1) throws IOException {
        Files.createDirectories(dest.getParent());
        IOException last = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            Path tmp = dest.resolveSibling(dest.getFileName() + ".part." + attempt);
            try {
                HttpURLConnection conn = openConnection(urlStr);
                try (InputStream in = conn.getInputStream()) {
                    Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
                }
                if (expectedSha1 != null && !expectedSha1.isEmpty() && !isValidFile(tmp, expectedSha1)) {
                    Files.deleteIfExists(tmp);
                    throw new IOException("SHA-1 mismatch downloading " + urlStr);
                }
                Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (IOException e) {
                Files.deleteIfExists(tmp);
                last = e;
            }
        }
        throw last;
    }

    private static HttpURLConnection openConnection(String urlStr) throws IOException {
        URL url = URI.create(urlStr).toURL();
        Proxy proxy = resolveHttpProxy();
        HttpURLConnection conn = (HttpURLConnection) (proxy != null ? url.openConnection(proxy) : url.openConnection());
        conn.setConnectTimeout(30_000);
        conn.setReadTimeout(120_000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", "jech-compat-harness/0.1.0");
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) {
            throw new IOException("HTTP " + code + " for " + urlStr);
        }
        return conn;
    }

    private static Proxy resolveHttpProxy() {
        Map<String, String> props = ForgeGradleProxyPlugin.collectProxyProperties();
        String host = props.getOrDefault("https.proxyHost", props.get("http.proxyHost"));
        String portStr = props.getOrDefault("https.proxyPort", props.get("http.proxyPort"));
        if (host != null && !host.isEmpty()) {
            int port = 80;
            if (portStr != null && !portStr.isEmpty()) {
                try {
                    port = Integer.parseInt(portStr.trim());
                } catch (NumberFormatException ignored) {
                }
            }
            return new Proxy(Proxy.Type.HTTP, new InetSocketAddress(host, port));
        }
        return null;
    }
}
