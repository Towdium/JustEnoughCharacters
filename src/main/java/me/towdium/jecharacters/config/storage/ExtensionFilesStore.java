package me.towdium.jecharacters.config.storage;

import me.towdium.jecharacters.config.core.ConfigLogger;
import me.towdium.jecharacters.config.core.JechConfigData;
import me.towdium.jecharacters.config.core.PolyphonePolicy;
import me.towdium.jecharacters.config.io.AtomicFileIO;
import me.towdium.jecharacters.config.io.JsoncParser;
import me.towdium.jecharacters.config.io.JsoncWriter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Hardened atomic persistence for structured JECH extension data:
 * <ul>
 *   <li>{@code config/jecharacters-shuangpin.json}: custom Shuangpin layouts (and one-time extraction of legacy scalar settings)</li>
 *   <li>{@code config/jecharacters-dict.tsv}: custom single-character readings</li>
 *   <li>{@code config/jecharacters-phrases.tsv}: custom multi-character phrase / polyphone readings</li>
 * </ul>
 */
public final class ExtensionFilesStore {

    public static final String SHUANGPIN_FILE = "jecharacters-shuangpin.json";
    public static final String CHAR_DICT_FILE = "jecharacters-dict.tsv";
    public static final String PHRASE_DICT_FILE = "jecharacters-phrases.tsv";

    private final Path configDir;

    public ExtensionFilesStore(Path configDir) {
        this.configDir = configDir.toAbsolutePath();
    }

    public Path configDir() {
        return configDir;
    }

    public Path shuangpinFile() {
        return configDir.resolve(SHUANGPIN_FILE);
    }

    public Path charDictFile() {
        return configDir.resolve(CHAR_DICT_FILE);
    }

    public Path phraseDictFile() {
        return configDir.resolve(PHRASE_DICT_FILE);
    }

    public LoadedExtensions load() {
        List<String> schemeJsonList = new ArrayList<String>();
        List<String> schemeIds = new ArrayList<String>();
        LegacyScalarMigration legacyScalars = null;

        Path spFile = shuangpinFile();
        if (Files.isRegularFile(spFile)) {
            try {
                String raw = AtomicFileIO.readUtf8(spFile);
                if (!raw.trim().isEmpty()) {
                    Map<String, Object> root = JsoncParser.parseObject(raw);
                    legacyScalars = extractLegacyScalars(root);
                    Object schemesObj = root.get("customSchemes");
                    if (schemesObj instanceof List) {
                        @SuppressWarnings("unchecked")
                        List<Object> arr = (List<Object>) schemesObj;
                        for (Object item : arr) {
                            if (item instanceof Map) {
                                @SuppressWarnings("unchecked")
                                Map<String, Object> schemeMap = (Map<String, Object>) item;
                                Object idObj = schemeMap.get("id");
                                if (idObj instanceof String && !((String) idObj).trim().isEmpty()) {
                                    schemeIds.add(((String) idObj).trim());
                                }
                                schemeJsonList.add(JsoncWriter.writePretty(schemeMap));
                            }
                        }
                    }
                }
            } catch (Exception e) {
                Path backup = AtomicFileIO.backupFile(spFile, "corrupt");
                ConfigLogger.Holder.get().error(
                        "Failed to parse " + spFile + "; backed up to " + backup, e);
            }
        }

        String charDictRaw = readTsvSafe(charDictFile());
        String phraseDictRaw = readTsvSafe(phraseDictFile());

        return new LoadedExtensions(
                Collections.unmodifiableList(schemeJsonList),
                Collections.unmodifiableList(schemeIds),
                charDictRaw,
                phraseDictRaw,
                legacyScalars
        );
    }

    public void save(
            List<String> customSchemeJsons,
            String charDictTsv,
            boolean hasUserChars,
            String phraseDictTsv,
            boolean hasUserPhrases
    ) throws IOException {
        Files.createDirectories(configDir);
        saveShuangpinSchemes(customSchemeJsons);

        if (hasUserChars || Files.isRegularFile(charDictFile())) {
            AtomicFileIO.writeUtf8Atomic(charDictFile(), charDictTsv != null ? charDictTsv : "");
        }
        if (hasUserPhrases || Files.isRegularFile(phraseDictFile())) {
            AtomicFileIO.writeUtf8Atomic(phraseDictFile(), phraseDictTsv != null ? phraseDictTsv : "");
        }
    }

    public void saveShuangpinSchemes(List<String> customSchemeJsons) throws IOException {
        List<Object> parsedSchemes = new ArrayList<Object>();
        if (customSchemeJsons != null) {
            for (String raw : customSchemeJsons) {
                if (raw == null || raw.trim().isEmpty()) {
                    continue;
                }
                try {
                    parsedSchemes.add(JsoncParser.parseObject(raw));
                } catch (Exception e) {
                    ConfigLogger.Holder.get().warn("Skipping malformed custom Shuangpin scheme JSON during save", e);
                }
            }
        }
        if (parsedSchemes.isEmpty() && !Files.isRegularFile(shuangpinFile())) {
            return;
        }
        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("schemaVersion", Integer.valueOf(2));
        root.put("customSchemes", parsedSchemes);
        AtomicFileIO.writeUtf8Atomic(shuangpinFile(), JsoncWriter.writePretty(root));
    }

    private static String readTsvSafe(Path file) {
        if (!Files.isRegularFile(file)) {
            return "";
        }
        try {
            return AtomicFileIO.readUtf8(file);
        } catch (IOException e) {
            ConfigLogger.Holder.get().error("Failed to read dictionary file " + file, e);
            return "";
        }
    }

    @SuppressWarnings("unchecked")
    private static LegacyScalarMigration extractLegacyScalars(Map<String, Object> root) {
        boolean hasLegacy = root.containsKey("useCustomShuangpin")
                || root.containsKey("activeCustomShuangpinId")
                || root.containsKey("extendedFuzzy")
                || root.containsKey("polyphoneMode")
                || root.containsKey("ui");
        if (!hasLegacy) {
            return null;
        }
        LegacyScalarMigration m = new LegacyScalarMigration();
        if (root.get("useCustomShuangpin") instanceof Boolean) {
            m.useCustomShuangpin = (Boolean) root.get("useCustomShuangpin");
        }
        if (root.get("activeCustomShuangpinId") instanceof String) {
            m.activeCustomShuangpinId = (String) root.get("activeCustomShuangpinId");
        }
        if (root.get("polyphoneMode") instanceof String) {
            m.polyphoneMode = PolyphonePolicy.parseOrNull((String) root.get("polyphoneMode"));
        }
        if (root.get("extendedFuzzy") instanceof Map) {
            Map<String, Object> ef = (Map<String, Object>) root.get("extendedFuzzy");
            m.l2n = asBooleanOrNull(ef.get("l2n"));
            m.f2h = asBooleanOrNull(ef.get("f2h"));
            m.r2l = asBooleanOrNull(ef.get("r2l"));
            m.k2g = asBooleanOrNull(ef.get("k2g"));
            m.iang2ian = asBooleanOrNull(ef.get("iang2ian"));
            m.uang2uan = asBooleanOrNull(ef.get("uang2uan"));
        }
        if (root.get("ui") instanceof Map) {
            Map<String, Object> ui = (Map<String, Object>) root.get("ui");
            if (ui.get("themeId") instanceof String) {
                m.uiThemeId = (String) ui.get("themeId");
            }
            m.uiReducedMotion = asBooleanOrNull(ui.get("reducedMotion"));
            m.uiSoundEnabled = asBooleanOrNull(ui.get("soundEnabled"));
        }
        return m;
    }

    private static Boolean asBooleanOrNull(Object o) {
        if (o instanceof Boolean) {
            return (Boolean) o;
        }
        if (o instanceof String) {
            String s = ((String) o).trim().toLowerCase();
            if ("true".equals(s)) return Boolean.TRUE;
            if ("false".equals(s)) return Boolean.FALSE;
        }
        return null;
    }

    public static final class LegacyScalarMigration {
        public Boolean useCustomShuangpin;
        public String activeCustomShuangpinId;
        public PolyphonePolicy polyphoneMode;
        public Boolean l2n;
        public Boolean f2h;
        public Boolean r2l;
        public Boolean k2g;
        public Boolean iang2ian;
        public Boolean uang2uan;
        public String uiThemeId;
        public Boolean uiReducedMotion;
        public Boolean uiSoundEnabled;

        public JechConfigData mergeInto(JechConfigData base) {
            JechConfigData.Builder b = base.toBuilder();
            if (useCustomShuangpin != null) b.useCustomShuangpin(useCustomShuangpin.booleanValue());
            if (activeCustomShuangpinId != null) b.activeCustomShuangpinId(activeCustomShuangpinId);
            if (polyphoneMode != null) b.polyphoneMode(polyphoneMode);
            if (l2n != null) b.enableFL2n(l2n.booleanValue());
            if (f2h != null) b.enableFF2h(f2h.booleanValue());
            if (r2l != null) b.enableFR2l(r2l.booleanValue());
            if (k2g != null) b.enableFK2g(k2g.booleanValue());
            if (iang2ian != null) b.enableFIang2ian(iang2ian.booleanValue());
            if (uang2uan != null) b.enableFUang2uan(uang2uan.booleanValue());
            if (uiThemeId != null) b.uiThemeId(uiThemeId);
            if (uiReducedMotion != null) b.uiReducedMotion(uiReducedMotion.booleanValue());
            if (uiSoundEnabled != null) b.uiSoundEnabled(uiSoundEnabled.booleanValue());
            return b.build();
        }
    }

    public static final class LoadedExtensions {
        private final List<String> customSchemeJsons;
        private final List<String> customSchemeIds;
        private final String charDictTsv;
        private final String phraseDictTsv;
        private final LegacyScalarMigration legacyScalars;

        public LoadedExtensions(
                List<String> customSchemeJsons,
                List<String> customSchemeIds,
                String charDictTsv,
                String phraseDictTsv,
                LegacyScalarMigration legacyScalars
        ) {
            this.customSchemeJsons = customSchemeJsons;
            this.customSchemeIds = customSchemeIds;
            this.charDictTsv = charDictTsv != null ? charDictTsv : "";
            this.phraseDictTsv = phraseDictTsv != null ? phraseDictTsv : "";
            this.legacyScalars = legacyScalars;
        }

        public static LoadedExtensions empty() {
            return new LoadedExtensions(
                    Collections.<String>emptyList(),
                    Collections.<String>emptyList(),
                    "",
                    "",
                    null
            );
        }

        public List<String> customSchemeJsons() { return customSchemeJsons; }
        public List<String> customSchemeIds() { return customSchemeIds; }
        public String charDictTsv() { return charDictTsv; }
        public String phraseDictTsv() { return phraseDictTsv; }
        public LegacyScalarMigration legacyScalars() { return legacyScalars; }
    }
}
