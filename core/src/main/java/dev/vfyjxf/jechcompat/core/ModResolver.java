package dev.vfyjxf.jechcompat.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.vfyjxf.jechcompat.api.spec.CompatSuiteSpec;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

/** Resolves and downloads mod JARs from CurseForge, Modrinth, Maven, and local paths with dependency recursion. */
public final class ModResolver {

    private static final String CF_API_BASE = "https://api.curseforge.com/v1";
    private static final String MODRINTH_API_BASE = "https://api.modrinth.com/v2";

    private final Path cacheDir;
    private final String curseForgeApiKey;
    private final boolean offline;
    private final HttpClient http;

    public record ResolvedMod(String source, String identifier, String fileName, Path localJar, String sha1) {}

    public ModResolver(Path cacheDir, String curseForgeApiKey, boolean offline) {
        this.cacheDir = cacheDir;
        this.curseForgeApiKey = curseForgeApiKey;
        this.offline = offline;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(20))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public List<ResolvedMod> resolveAll(CompatSuiteSpec spec) throws IOException, InterruptedException {
        Files.createDirectories(cacheDir);
        List<ResolvedMod> resolved = new ArrayList<>();
        Set<String> visitedKeys = new HashSet<>();
        for (CompatSuiteSpec.ModDependencySpec dep : spec.environment.mods) {
            resolveDependency(dep, spec.mcVersion, spec.loader, resolved, visitedKeys);
        }
        return resolved;
    }

    private void resolveDependency(
            CompatSuiteSpec.ModDependencySpec dep,
            String mcVersion,
            String loader,
            List<ResolvedMod> out,
            Set<String> visited
    ) throws IOException, InterruptedException {
        String source = dep.source == null ? "" : dep.source.toLowerCase();
        switch (source) {
            case "local" -> resolveLocal(dep, out, visited);
            case "curseforge" -> resolveCurseForge(dep, mcVersion, loader, out, visited);
            case "modrinth" -> resolveModrinth(dep, mcVersion, loader, out, visited);
            case "maven" -> resolveMaven(dep, out, visited);
            default -> throw new IllegalArgumentException("Unsupported mod source: " + dep.source);
        }
    }

    private void resolveLocal(
            CompatSuiteSpec.ModDependencySpec dep,
            List<ResolvedMod> out,
            Set<String> visited
    ) throws IOException {
        if (dep.path == null || dep.path.isBlank()) {
            throw new IllegalArgumentException("Local mod dependency missing 'path'");
        }
        Path jar = Path.of(dep.path).toAbsolutePath().normalize();
        if (!Files.isRegularFile(jar)) {
            if (dep.optional) {
                return;
            }
            throw new IOException("Local mod JAR not found: " + jar);
        }
        String key = "local:" + jar;
        if (!visited.add(key)) {
            return;
        }
        out.add(new ResolvedMod("local", jar.getFileName().toString(), jar.getFileName().toString(), jar, sha1Of(jar)));
    }

    private void resolveCurseForge(
            CompatSuiteSpec.ModDependencySpec dep,
            String mcVersion,
            String loader,
            List<ResolvedMod> out,
            Set<String> visited
    ) throws IOException, InterruptedException {
        if (dep.projectId == null) {
            throw new IllegalArgumentException("CurseForge dependency missing 'project_id'");
        }
        String key = "cf:" + dep.projectId;
        if (!visited.add(key)) {
            return;
        }
        if (offline) {
            Path cached = findCachedJar(cacheDir.resolve("curseforge").resolve(String.valueOf(dep.projectId)));
            if (cached != null) {
                out.add(new ResolvedMod("curseforge", key, cached.getFileName().toString(), cached, sha1Of(cached)));
                return;
            }
            throw new IOException("Offline mode enabled and no cached CurseForge JAR found for project " + dep.projectId);
        }
        if (curseForgeApiKey == null || curseForgeApiKey.isBlank()) {
            throw new IllegalStateException(
                    "CF_API_KEY is required for CurseForge downloads (set env var CF_API_KEY or .env.local)");
        }

        JsonObject fileObj = dep.fileId != null
                ? fetchCurseForgeFile(dep.projectId, dep.fileId)
                : selectCurseForgeFile(dep.projectId, mcVersion, loader, dep.versionStrategy);

        long fileId = fileObj.get("id").getAsLong();
        String fileName = fileObj.get("fileName").getAsString();
        String downloadUrl = extractCfDownloadUrl(fileObj, fileId, fileName);
        String expectedSha1 = extractCfHash(fileObj, 1);

        Path target = cacheDir.resolve("curseforge")
                .resolve(String.valueOf(dep.projectId))
                .resolve(String.valueOf(fileId))
                .resolve(fileName);
        downloadIfMissing(downloadUrl, target, expectedSha1, "SHA-1");
        out.add(new ResolvedMod("curseforge", key + ":" + fileId, fileName, target, sha1Of(target)));

        if (dep.resolveDependencies && fileObj.has("dependencies") && fileObj.get("dependencies").isJsonArray()) {
            for (JsonElement elem : fileObj.getAsJsonArray("dependencies")) {
                JsonObject rel = elem.getAsJsonObject();
                // CurseForge relationType 3 == RequiredDependency
                if (rel.has("relationType") && rel.get("relationType").getAsInt() == 3) {
                    long reqModId = rel.get("modId").getAsLong();
                    CompatSuiteSpec.ModDependencySpec child = new CompatSuiteSpec.ModDependencySpec();
                    child.source = "curseforge";
                    child.projectId = reqModId;
                    child.versionStrategy = dep.versionStrategy;
                    child.resolveDependencies = true;
                    resolveCurseForge(child, mcVersion, loader, out, visited);
                }
            }
        }
    }

    private JsonObject fetchCurseForgeFile(long projectId, long fileId) throws IOException, InterruptedException {
        String url = CF_API_BASE + "/mods/" + projectId + "/files/" + fileId;
        JsonObject root = getJson(url, true);
        return root.getAsJsonObject("data");
    }

    private JsonObject selectCurseForgeFile(
            long projectId,
            String mcVersion,
            String loader,
            String strategy
    ) throws IOException, InterruptedException {
        int loaderType = mapCfLoaderType(loader);
        String url = CF_API_BASE + "/mods/" + projectId + "/files?gameVersion="
                + URLEncoder.encode(mcVersion, StandardCharsets.UTF_8)
                + "&modLoaderType=" + loaderType + "&pageSize=25";
        JsonObject root = getJson(url, true);
        JsonArray data = root.getAsJsonArray("data");
        if (data == null || data.isEmpty()) {
            throw new IOException("No CurseForge files found for project " + projectId
                    + " (mc=" + mcVersion + ", loader=" + loader + ")");
        }
        List<JsonObject> candidates = new ArrayList<>();
        for (JsonElement e : data) {
            candidates.add(e.getAsJsonObject());
        }
        candidates.sort(Comparator.comparing(o -> o.get("fileDate").getAsString(), Comparator.reverseOrder()));
        if ("latest_release".equalsIgnoreCase(strategy)) {
            for (JsonObject c : candidates) {
                if (c.has("releaseType") && c.get("releaseType").getAsInt() == 1) {
                    return c;
                }
            }
        }
        return candidates.get(0);
    }

    private static int mapCfLoaderType(String loader) {
        if (loader == null) return 6;
        return switch (loader.toLowerCase()) {
            case "forge" -> 1;
            case "fabric" -> 4;
            case "quilt" -> 5;
            default -> 6; // NeoForge
        };
    }

    private static String extractCfDownloadUrl(JsonObject fileObj, long fileId, String fileName) {
        if (fileObj.has("downloadUrl") && !fileObj.get("downloadUrl").isJsonNull()) {
            String url = fileObj.get("downloadUrl").getAsString();
            if (!url.isBlank()) {
                return url;
            }
        }
        // Fallback CDN pattern when downloadUrl is null for distribution-restricted projects
        long part1 = fileId / 1000;
        long part2 = fileId % 1000;
        return "https://edge.forgecdn.net/files/" + part1 + "/" + part2 + "/"
                + URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String extractCfHash(JsonObject fileObj, int algoId) {
        if (!fileObj.has("hashes") || !fileObj.get("hashes").isJsonArray()) {
            return null;
        }
        for (JsonElement e : fileObj.getAsJsonArray("hashes")) {
            JsonObject h = e.getAsJsonObject();
            if (h.has("algo") && h.get("algo").getAsInt() == algoId) {
                return h.get("value").getAsString();
            }
        }
        return null;
    }

    private void resolveModrinth(
            CompatSuiteSpec.ModDependencySpec dep,
            String mcVersion,
            String loader,
            List<ResolvedMod> out,
            Set<String> visited
    ) throws IOException, InterruptedException {
        String slug = dep.slug != null ? dep.slug : dep.name;
        if (slug == null || slug.isBlank()) {
            throw new IllegalArgumentException("Modrinth dependency missing 'slug'");
        }
        String key = "mr:" + slug;
        if (!visited.add(key)) {
            return;
        }
        if (offline) {
            Path cached = findCachedJar(cacheDir.resolve("modrinth").resolve(slug));
            if (cached != null) {
                out.add(new ResolvedMod("modrinth", key, cached.getFileName().toString(), cached, sha1Of(cached)));
                return;
            }
            throw new IOException("Offline mode enabled and no cached Modrinth JAR found for " + slug);
        }

        String url = MODRINTH_API_BASE + "/project/" + URLEncoder.encode(slug, StandardCharsets.UTF_8)
                + "/version?loaders=" + URLEncoder.encode("[\"" + loader.toLowerCase() + "\"]", StandardCharsets.UTF_8)
                + "&game_versions=" + URLEncoder.encode("[\"" + mcVersion + "\"]", StandardCharsets.UTF_8);
        JsonElement parsed = getJsonElement(url, false);
        JsonArray versions = parsed.getAsJsonArray();
        if (versions.isEmpty()) {
            throw new IOException("No Modrinth versions found for " + slug + " (" + mcVersion + "/" + loader + ")");
        }
        JsonObject chosen = versions.get(0).getAsJsonObject();
        if (dep.version != null && !dep.version.isBlank()) {
            for (JsonElement v : versions) {
                JsonObject obj = v.getAsJsonObject();
                if (dep.version.equals(obj.get("version_number").getAsString())
                        || dep.version.equals(obj.get("id").getAsString())) {
                    chosen = obj;
                    break;
                }
            }
        }
        String versionId = chosen.get("id").getAsString();
        JsonArray files = chosen.getAsJsonArray("files");
        JsonObject primary = files.get(0).getAsJsonObject();
        for (JsonElement f : files) {
            JsonObject fo = f.getAsJsonObject();
            if (fo.has("primary") && fo.get("primary").getAsBoolean()) {
                primary = fo;
                break;
            }
        }
        String fileName = primary.get("filename").getAsString();
        String downloadUrl = primary.get("url").getAsString();
        String sha1 = primary.has("hashes") && primary.getAsJsonObject("hashes").has("sha1")
                ? primary.getAsJsonObject("hashes").get("sha1").getAsString()
                : null;

        Path target = cacheDir.resolve("modrinth").resolve(slug).resolve(versionId).resolve(fileName);
        downloadIfMissing(downloadUrl, target, sha1, "SHA-1");
        out.add(new ResolvedMod("modrinth", key + ":" + versionId, fileName, target, sha1Of(target)));

        if (dep.resolveDependencies && chosen.has("dependencies") && chosen.get("dependencies").isJsonArray()) {
            for (JsonElement d : chosen.getAsJsonArray("dependencies")) {
                JsonObject rel = d.getAsJsonObject();
                if ("required".equals(rel.get("dependency_type").getAsString())
                        && rel.has("project_id") && !rel.get("project_id").isJsonNull()) {
                    CompatSuiteSpec.ModDependencySpec child = new CompatSuiteSpec.ModDependencySpec();
                    child.source = "modrinth";
                    child.slug = rel.get("project_id").getAsString();
                    child.resolveDependencies = true;
                    resolveModrinth(child, mcVersion, loader, out, visited);
                }
            }
        }
    }

    private void resolveMaven(
            CompatSuiteSpec.ModDependencySpec dep,
            List<ResolvedMod> out,
            Set<String> visited
    ) throws IOException, InterruptedException {
        if (dep.coordinates == null || dep.repositoryUrl == null) {
            throw new IllegalArgumentException("Maven dependency requires 'coordinates' and 'repository_url'");
        }
        String key = "maven:" + dep.coordinates;
        if (!visited.add(key)) {
            return;
        }
        String[] parts = dep.coordinates.split(":");
        if (parts.length < 3) {
            throw new IllegalArgumentException("Invalid maven coordinates: " + dep.coordinates);
        }
        String groupPath = parts[0].replace('.', '/');
        String artifact = parts[1];
        String version = parts[2];
        String fileName = artifact + "-" + version + ".jar";
        String base = dep.repositoryUrl.endsWith("/") ? dep.repositoryUrl : dep.repositoryUrl + "/";
        String url = base + groupPath + "/" + artifact + "/" + version + "/" + fileName;
        Path target = cacheDir.resolve("maven").resolve(groupPath).resolve(artifact).resolve(version).resolve(fileName);
        if (!offline) {
            downloadIfMissing(url, target, null, "SHA-1");
        } else if (!Files.isRegularFile(target)) {
            throw new IOException("Offline mode enabled and Maven artifact not cached: " + target);
        }
        out.add(new ResolvedMod("maven", key, fileName, target, sha1Of(target)));
    }

    private JsonObject getJson(String url, boolean useCfKey) throws IOException, InterruptedException {
        return getJsonElement(url, useCfKey).getAsJsonObject();
    }

    private JsonElement getJsonElement(String url, boolean useCfKey) throws IOException, InterruptedException {
        HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json")
                .header("User-Agent", "jech-compat-harness/0.1.0");
        if (useCfKey) {
            req.header("x-api-key", curseForgeApiKey);
        }
        HttpResponse<String> resp = http.send(req.GET().build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IOException("HTTP " + resp.statusCode() + " from " + url + ": " + resp.body());
        }
        return JsonParser.parseString(resp.body());
    }

    private void downloadIfMissing(String url, Path target, String expectedHash, String algo)
            throws IOException, InterruptedException {
        if (Files.isRegularFile(target)) {
            if (expectedHash == null || expectedHash.equalsIgnoreCase(hashOf(target, algo))) {
                return;
            }
        }
        Files.createDirectories(target.getParent());
        Path tmp = target.resolveSibling(target.getFileName() + ".part");
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMinutes(3))
                .header("User-Agent", "jech-compat-harness/0.1.0")
                .GET()
                .build();
        HttpResponse<InputStream> resp = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IOException("Failed to download " + url + " (HTTP " + resp.statusCode() + ")");
        }
        try (InputStream in = resp.body()) {
            Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
        }
        if (expectedHash != null && !expectedHash.isBlank()) {
            String actual = hashOf(tmp, algo);
            if (!expectedHash.equalsIgnoreCase(actual)) {
                Files.deleteIfExists(tmp);
                throw new IOException("Hash mismatch for " + target.getFileName()
                        + " (expected=" + expectedHash + ", actual=" + actual + ")");
            }
        }
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private static Path findCachedJar(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) {
            return null;
        }
        try (var walk = Files.walk(dir)) {
            return walk.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".jar"))
                    .findFirst()
                    .orElse(null);
        }
    }

    private static String sha1Of(Path file) throws IOException {
        return hashOf(file, "SHA-1");
    }

    private static String hashOf(Path file, String algo) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance(algo);
            try (InputStream in = Files.newInputStream(file)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    md.update(buf, 0, n);
                }
            }
            return HexFormat.of().formatHex(md.digest());
        } catch (Exception e) {
            throw new IOException("Failed to compute " + algo + " for " + file, e);
        }
    }
}
