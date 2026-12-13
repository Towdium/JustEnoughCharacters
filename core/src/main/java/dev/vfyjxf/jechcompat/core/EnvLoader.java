package dev.vfyjxf.jechcompat.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Loads sensitive configuration such as CF_API_KEY from environment variables or gitignored .env.local. */
public final class EnvLoader {

    private EnvLoader() {}

    public static String resolve(String key, Path projectRoot) {
        String env = System.getenv(key);
        if (env != null && !env.isBlank()) {
            return env.trim();
        }
        String prop = System.getProperty(key);
        if (prop != null && !prop.isBlank()) {
            return prop.trim();
        }
        Map<String, String> local = loadDotEnv(projectRoot.resolve(".env.local"));
        String value = local.get(key);
        if (value != null && !value.isBlank()) {
            return value.trim();
        }
        return null;
    }

    private static Map<String, String> loadDotEnv(Path path) {
        Map<String, String> result = new LinkedHashMap<>();
        if (path == null || !Files.isRegularFile(path)) {
            return result;
        }
        try {
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            for (String raw : lines) {
                String line = raw.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                int idx = line.indexOf('=');
                if (idx <= 0) {
                    continue;
                }
                String k = line.substring(0, idx).trim();
                String v = line.substring(idx + 1).trim();
                if ((v.startsWith("\"") && v.endsWith("\"")) || (v.startsWith("'") && v.endsWith("'"))) {
                    v = v.substring(1, v.length() - 1);
                }
                result.put(k, v);
            }
        } catch (IOException ignored) {
            // Optional local file
        }
        return result;
    }
}
