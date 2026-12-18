package me.towdium.jecharacters;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.towdium.jecharacters.ui.model.DictCodec;
import me.towdium.jecharacters.ui.model.DictEntry;
import me.towdium.jecharacters.ui.model.JechConfigSnapshot;
import me.towdium.jecharacters.ui.model.PhraseEntry;
import me.towdium.jecharacters.ui.model.ShuangpinScheme;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Shared Java 8 loader-independent persistence for extended JECH features:
 * <ul>
 *   <li>{@code config/jecharacters-shuangpin.json}</li>
 *   <li>{@code config/jecharacters-dict.tsv}</li>
 *   <li>{@code config/jecharacters-phrases.tsv}</li>
 * </ul>
 */
public final class JechExtensionStorage {

    private static final Logger LOGGER = LogManager.getLogger("Jech ExtensionStorage");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static Path configDir = Paths.get("config");

    private JechExtensionStorage() {
    }

    public static void setConfigDir(Path dir) {
        if (dir != null) {
            configDir = dir;
        }
    }

    public static Path configDir() {
        return configDir;
    }

    public static Path shuangpinFile() {
        return configDir.resolve("jecharacters-shuangpin.json");
    }

    public static Path charDictFile() {
        return configDir.resolve("jecharacters-dict.tsv");
    }

    public static Path phraseDictFile() {
        return configDir.resolve("jecharacters-phrases.tsv");
    }

    public static void loadAllIntoConfig() {
        loadShuangpinAndPrefs();
        loadDictionaries();
    }

    public static void saveAllFromConfig() {
        try {
            Files.createDirectories(configDir);
            saveShuangpinAndPrefs();
            saveDictionaries();
        } catch (IOException e) {
            LOGGER.error("Failed to save JECH extended configuration", e);
        }
    }

    private static void loadShuangpinAndPrefs() {
        Path file = shuangpinFile();
        if (!Files.exists(file)) {
            return;
        }
        try {
            String raw = readUtf8(file);
            JsonObject root = new JsonParser().parse(raw).getAsJsonObject();

            if (root.has("useCustomShuangpin")) {
                JechConfig.useCustomShuangpin = root.get("useCustomShuangpin").getAsBoolean();
            }
            if (root.has("activeCustomShuangpinId")) {
                JechConfig.activeCustomShuangpinId = root.get("activeCustomShuangpinId").getAsString();
            }
            if (root.has("extendedFuzzy") && root.get("extendedFuzzy").isJsonObject()) {
                JsonObject ef = root.getAsJsonObject("extendedFuzzy");
                JechConfig.enableFL2n = getBool(ef, "l2n", JechConfig.enableFL2n);
                JechConfig.enableFF2h = getBool(ef, "f2h", JechConfig.enableFF2h);
                JechConfig.enableFR2l = getBool(ef, "r2l", JechConfig.enableFR2l);
                JechConfig.enableFK2g = getBool(ef, "k2g", JechConfig.enableFK2g);
                JechConfig.enableFIang2ian = getBool(ef, "iang2ian", JechConfig.enableFIang2ian);
                JechConfig.enableFUang2uan = getBool(ef, "uang2uan", JechConfig.enableFUang2uan);
            }
            if (root.has("polyphoneMode")) {
                try {
                    JechConfig.polyphoneMode = JechConfigSnapshot.PolyphoneModeOption.valueOf(root.get("polyphoneMode").getAsString());
                } catch (IllegalArgumentException ignored) {
                }
            }
            if (root.has("ui") && root.get("ui").isJsonObject()) {
                JsonObject ui = root.getAsJsonObject("ui");
                if (ui.has("themeId")) {
                    JechConfig.uiThemeId = ui.get("themeId").getAsString();
                }
                JechConfig.uiReducedMotion = getBool(ui, "reducedMotion", JechConfig.uiReducedMotion);
                JechConfig.uiSoundEnabled = getBool(ui, "soundEnabled", JechConfig.uiSoundEnabled);
            }
            JechConfig.customShuangpinSchemes.clear();
            if (root.has("customSchemes") && root.get("customSchemes").isJsonArray()) {
                JsonArray arr = root.getAsJsonArray("customSchemes");
                for (JsonElement el : arr) {
                    try {
                        JechConfig.customShuangpinSchemes.add(ShuangpinScheme.fromJson(GSON.toJson(el)));
                    } catch (Exception ex) {
                        LOGGER.warn("Skipping invalid custom Shuangpin scheme entry", ex);
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.error("Failed to load {}", file, e);
        }
    }

    private static void saveShuangpinAndPrefs() throws IOException {
        JsonObject root = new JsonObject();
        root.addProperty("useCustomShuangpin", JechConfig.useCustomShuangpin);
        root.addProperty("activeCustomShuangpinId", JechConfig.activeCustomShuangpinId);
        root.addProperty("polyphoneMode", JechConfig.polyphoneMode.name());

        JsonObject ef = new JsonObject();
        ef.addProperty("l2n", JechConfig.enableFL2n);
        ef.addProperty("f2h", JechConfig.enableFF2h);
        ef.addProperty("r2l", JechConfig.enableFR2l);
        ef.addProperty("k2g", JechConfig.enableFK2g);
        ef.addProperty("iang2ian", JechConfig.enableFIang2ian);
        ef.addProperty("uang2uan", JechConfig.enableFUang2uan);
        root.add("extendedFuzzy", ef);

        JsonObject ui = new JsonObject();
        ui.addProperty("themeId", JechConfig.uiThemeId);
        ui.addProperty("reducedMotion", JechConfig.uiReducedMotion);
        ui.addProperty("soundEnabled", JechConfig.uiSoundEnabled);
        root.add("ui", ui);

        JsonParser parser = new JsonParser();
        JsonArray schemes = new JsonArray();
        for (ShuangpinScheme scheme : JechConfig.customShuangpinSchemes) {
            schemes.add(parser.parse(scheme.toJson()));
        }
        root.add("customSchemes", schemes);

        writeUtf8(shuangpinFile(), GSON.toJson(root));
    }

    private static void loadDictionaries() {
        JechConfig.userCharEntries.clear();
        Path charFile = charDictFile();
        if (Files.exists(charFile)) {
            try {
                JechConfig.userCharEntries.addAll(DictCodec.parseCharTsv(readUtf8(charFile)));
            } catch (IOException e) {
                LOGGER.error("Failed to load custom char dictionary {}", charFile, e);
            }
        }

        JechConfig.userPhraseEntries.clear();
        Path phraseFile = phraseDictFile();
        if (Files.exists(phraseFile)) {
            try {
                JechConfig.userPhraseEntries.addAll(DictCodec.parsePhraseTsv(readUtf8(phraseFile)));
            } catch (IOException e) {
                LOGGER.error("Failed to load custom phrase dictionary {}", phraseFile, e);
            }
        }
    }

    private static void saveDictionaries() throws IOException {
        List<DictEntry> userChars = new ArrayList<DictEntry>();
        for (DictEntry e : JechConfig.userCharEntries) {
            if (!e.builtin()) {
                userChars.add(e);
            }
        }
        if (!userChars.isEmpty() || Files.exists(charDictFile())) {
            writeUtf8(charDictFile(), DictCodec.serializeCharTsv(userChars));
        }

        List<PhraseEntry> userPhrases = new ArrayList<PhraseEntry>();
        for (PhraseEntry e : JechConfig.userPhraseEntries) {
            if (!e.builtin()) {
                userPhrases.add(e);
            }
        }
        if (!userPhrases.isEmpty() || Files.exists(phraseDictFile())) {
            writeUtf8(phraseDictFile(), DictCodec.serializePhraseTsv(userPhrases));
        }
    }

    private static String readUtf8(Path path) throws IOException {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    private static void writeUtf8(Path path, String content) throws IOException {
        Files.write(path, content.getBytes(StandardCharsets.UTF_8));
    }

    public static boolean openConfigFolder() {
        try {
            Path dir = configDir.toAbsolutePath();
            Files.createDirectories(dir);
            String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            ProcessBuilder pb;
            if (os.contains("mac")) {
                pb = new ProcessBuilder("open", dir.toString());
            } else if (os.contains("win")) {
                pb = new ProcessBuilder("explorer.exe", dir.toString());
            } else {
                pb = new ProcessBuilder("xdg-open", dir.toString());
            }
            pb.start();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean getBool(JsonObject obj, String key, boolean fallback) {
        return obj.has(key) ? obj.get(key).getAsBoolean() : fallback;
    }
}
