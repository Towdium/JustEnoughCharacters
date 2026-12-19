package me.towdium.jecharacters.probe.runtime;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.towdium.jecharacters.probe.model.ProbeReport;
import me.towdium.jecharacters.probe.model.ProbeReport.CandidateRuntimeResult;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Safely appends probe-verified targets into JECh's {@code config/jecharacters-extra.json}
 * so the player immediately enjoys pinyin search after removing the temporary probe mod,
 * without waiting for an upstream JECh release.
 */
public final class JechExtraConfigAppender {

    public static final String EXTRA_CONFIG_FILE = "jecharacters-extra.json";

    private static final Logger LOGGER = LogManager.getLogger("JechProbeExtraConfig");
    private static final Gson PRETTY_GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();
    private static final Set<String> ALWAYS_SUPPORTED_TYPES = Set.of("contains", "regExp", "suffix");

    private JechExtraConfigAppender() {
    }

    public static AppendResult appendVerifiedHits(
            Path configDir,
            ProbeReport report,
            boolean allowStartsWith
    ) throws IOException {
        Path extraFile = (configDir != null ? configDir : Path.of("config")).resolve(EXTRA_CONFIG_FILE);
        JsonObject root = loadOrCreateTemplate(extraFile);

        boolean canWriteStartsWith = allowStartsWith || root.has("startsWith");
        List<String> added = new ArrayList<>();
        List<String> skippedUnsupported = new ArrayList<>();

        for (CandidateRuntimeResult r : report.results) {
            if (r.pinyinDeltaHits <= 0 || r.alreadyConfigured || r.errors > 0) {
                continue;
            }
            if (r.target == null || r.target.isBlank() || r.target.contains(" ")) {
                continue;
            }
            // Never auto-append String.equals targets to extra config to avoid breaking non-search logic
            if ("equals".equals(r.type)) {
                continue;
            }
            if ("startsWith".equals(r.type) && !canWriteStartsWith) {
                skippedUnsupported.add(r.type + ":" + r.target);
                continue;
            }
            if (!ALWAYS_SUPPORTED_TYPES.contains(r.type) && !"startsWith".equals(r.type)) {
                continue;
            }

            JsonObject section = getOrCreateSection(root, r.type);
            JsonArray additional = getOrCreateAdditionalArray(section);
            Set<String> existing = readStringSet(additional);
            if (!existing.contains(r.target)) {
                additional.add(r.target);
                added.add(r.type + ":" + r.target);
            }
        }

        if (!added.isEmpty()) {
            Files.createDirectories(extraFile.getParent());
            String json = PRETTY_GSON.toJson(root);
            Path tmp = extraFile.resolveSibling(EXTRA_CONFIG_FILE + ".tmp");
            Files.writeString(tmp, json, StandardCharsets.UTF_8);
            try {
                Files.move(tmp, extraFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicUnsupported) {
                Files.move(tmp, extraFile, StandardCopyOption.REPLACE_EXISTING);
            }
            LOGGER.info("Appended {} probe-verified target(s) to {}", added.size(), extraFile);
        }

        return new AppendResult(extraFile, added, skippedUnsupported);
    }

    private static JsonObject loadOrCreateTemplate(Path file) {
        if (Files.isRegularFile(file)) {
            try {
                String raw = Files.readString(file, StandardCharsets.UTF_8);
                if (!raw.isBlank()) {
                    JsonElement parsed = JsonParser.parseString(raw);
                    if (parsed.isJsonObject()) {
                        JsonObject obj = parsed.getAsJsonObject();
                        ensureBaseTemplateKeys(obj);
                        return obj;
                    }
                }
            } catch (Exception e) {
                LOGGER.warn("Failed to parse existing {}, recreating template safely", file, e);
            }
        }
        JsonObject template = new JsonObject();
        ensureBaseTemplateKeys(template);
        return template;
    }

    private static void ensureBaseTemplateKeys(JsonObject obj) {
        if (!obj.has("removals") || !obj.get("removals").isJsonArray()) {
            obj.add("removals", new JsonArray());
        }
        for (String key : List.of("contains", "equals", "suffix", "regExp")) {
            getOrCreateAdditionalArray(getOrCreateSection(obj, key));
        }
    }

    private static JsonObject getOrCreateSection(JsonObject root, String key) {
        JsonElement el = root.get(key);
        if (el != null && el.isJsonObject()) {
            return el.getAsJsonObject();
        }
        JsonObject sec = new JsonObject();
        sec.add("additional", new JsonArray());
        root.add(key, sec);
        return sec;
    }

    private static JsonArray getOrCreateAdditionalArray(JsonObject section) {
        JsonElement el = section.get("additional");
        if (el != null && el.isJsonArray()) {
            return el.getAsJsonArray();
        }
        JsonArray arr = new JsonArray();
        section.add("additional", arr);
        return arr;
    }

    private static Set<String> readStringSet(JsonArray arr) {
        Set<String> set = new LinkedHashSet<>();
        for (JsonElement el : arr) {
            if (el.isJsonPrimitive()) {
                set.add(el.getAsString());
            }
        }
        return set;
    }

    public record AppendResult(
            Path file,
            List<String> addedTargets,
            List<String> skippedUnsupportedTargets
    ) {
    }
}
