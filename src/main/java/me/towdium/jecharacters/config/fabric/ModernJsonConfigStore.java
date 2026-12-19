package me.towdium.jecharacters.config.fabric;

import me.towdium.jecharacters.config.core.ConfigDiagnostics;
import me.towdium.jecharacters.config.core.ConfigLogger;
import me.towdium.jecharacters.config.core.JechConfigData;
import me.towdium.jecharacters.config.core.JechConfigSchema;
import me.towdium.jecharacters.config.core.KeyboardPreset;
import me.towdium.jecharacters.config.core.PolyphonePolicy;
import me.towdium.jecharacters.config.io.AtomicFileIO;
import me.towdium.jecharacters.config.io.ConfigFileWatcher;
import me.towdium.jecharacters.config.io.JsoncParser;
import me.towdium.jecharacters.config.io.JsoncWriter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Modern, schema-versioned, self-healing JSON/JSONC configuration store for Fabric.
 * <p>Guarantees:
 * <ul>
 *   <li>Strict UTF-8 (with BOM tolerance) and atomic temp-file writes</li>
 *   <li>Lenient JSONC/JSON5 read (supports {@code //}, {@code /* *&#47;}, trailing commas, single quotes)</li>
 *   <li>Clean strict RFC 8259 JSON v2 output with real JSON booleans</li>
 *   <li>Automatic migration from legacy {@code SimpleJsonConfig} v1 (PascalCase keys + stringified booleans)</li>
 *   <li>Per-field type coercion &amp; fallback without losing valid sibling fields</li>
 *   <li>Automatic timestamped backup &amp; clean regeneration on file-level corruption</li>
 *   <li>Unknown top-level and per-category user key preservation across round-trips</li>
 *   <li>Optional debounced hot-reload file watcher with content-hash self-write suppression</li>
 * </ul>
 */
public final class ModernJsonConfigStore {

    public static final String DEFAULT_FILE_NAME = "jecharacters.json";

    private static final Set<String> KNOWN_TOP_KEYS = new HashSet<String>(Arrays.asList(
            JechConfigSchema.JSON_KEY_SCHEMA_VERSION.toLowerCase(Locale.ROOT),
            JechConfigSchema.JSON_CAT_GENERAL.toLowerCase(Locale.ROOT),
            JechConfigSchema.JSON_CAT_EXTENDED_FUZZY.toLowerCase(Locale.ROOT),
            JechConfigSchema.JSON_CAT_SHUANGPIN.toLowerCase(Locale.ROOT),
            JechConfigSchema.JSON_CAT_UI.toLowerCase(Locale.ROOT),
            JechConfigSchema.JSON_CAT_UTILITIES.toLowerCase(Locale.ROOT)
    ));

    private static final Set<String> KNOWN_GENERAL_KEYS = new HashSet<String>(Arrays.asList(
            JechConfigSchema.KEY_ENUM_KEYBOARD.toLowerCase(Locale.ROOT),
            JechConfigSchema.KEY_ENABLE_F_ZH2Z.toLowerCase(Locale.ROOT),
            JechConfigSchema.KEY_ENABLE_F_SH2S.toLowerCase(Locale.ROOT),
            JechConfigSchema.KEY_ENABLE_F_CH2C.toLowerCase(Locale.ROOT),
            JechConfigSchema.KEY_ENABLE_F_ANG2AN.toLowerCase(Locale.ROOT),
            JechConfigSchema.KEY_ENABLE_F_ING2IN.toLowerCase(Locale.ROOT),
            JechConfigSchema.KEY_ENABLE_F_ENG2EN.toLowerCase(Locale.ROOT),
            JechConfigSchema.KEY_ENABLE_F_U2V.toLowerCase(Locale.ROOT),
            JechConfigSchema.KEY_ENABLE_CHAT.toLowerCase(Locale.ROOT),
            JechConfigSchema.KEY_ENABLE_QUOTE.toLowerCase(Locale.ROOT)
    ));

    private static final Set<String> KNOWN_EXT_FUZZY_KEYS = new HashSet<String>(Arrays.asList(
            JechConfigSchema.KEY_ENABLE_F_L2N.toLowerCase(Locale.ROOT),
            JechConfigSchema.KEY_ENABLE_F_F2H.toLowerCase(Locale.ROOT),
            JechConfigSchema.KEY_ENABLE_F_R2L.toLowerCase(Locale.ROOT),
            JechConfigSchema.KEY_ENABLE_F_K2G.toLowerCase(Locale.ROOT),
            JechConfigSchema.KEY_ENABLE_F_IANG2IAN.toLowerCase(Locale.ROOT),
            JechConfigSchema.KEY_ENABLE_F_UANG2UAN.toLowerCase(Locale.ROOT),
            JechConfigSchema.KEY_POLYPHONE_MODE.toLowerCase(Locale.ROOT),
            "l2n", "f2h", "r2l", "k2g", "iang2ian", "uang2uan"
    ));

    private static final Set<String> KNOWN_SHUANGPIN_KEYS = new HashSet<String>(Arrays.asList(
            JechConfigSchema.KEY_USE_CUSTOM_SHUANGPIN.toLowerCase(Locale.ROOT),
            JechConfigSchema.KEY_ACTIVE_CUSTOM_SHUANGPIN_ID.toLowerCase(Locale.ROOT)
    ));

    private static final Set<String> KNOWN_UI_KEYS = new HashSet<String>(Arrays.asList(
            JechConfigSchema.KEY_UI_THEME_ID.toLowerCase(Locale.ROOT),
            JechConfigSchema.KEY_UI_REDUCED_MOTION.toLowerCase(Locale.ROOT),
            JechConfigSchema.KEY_UI_SOUND_ENABLED.toLowerCase(Locale.ROOT)
    ));

    private static final Set<String> KNOWN_UTILITIES_KEYS = new HashSet<String>(Arrays.asList(
            JechConfigSchema.KEY_ENABLE_VERBOSE.toLowerCase(Locale.ROOT)
    ));

    private final Path configFile;
    private final boolean enableWatcher;
    private final long watcherDebounceMs;

    private final Object ioLock = new Object();
    private volatile JechConfigData cachedData = JechConfigData.defaults();
    private volatile boolean loaded = false;
    private volatile ConfigDiagnostics diagnostics;
    private volatile ConfigFileWatcher watcher;

    // Preserved unknown fields across load/save cycles
    private final Map<String, Object> unknownTopLevel = new LinkedHashMap<String, Object>();
    private final Map<String, Map<String, Object>> unknownPerSection = new LinkedHashMap<String, Map<String, Object>>();

    public ModernJsonConfigStore(Path configFile) {
        this(configFile, true, 250L);
    }

    public ModernJsonConfigStore(Path configFile, boolean enableWatcher, long watcherDebounceMs) {
        this.configFile = configFile.toAbsolutePath();
        this.enableWatcher = enableWatcher;
        this.watcherDebounceMs = watcherDebounceMs;
        this.diagnostics = ConfigDiagnostics.builder("fabric-modern-json")
                .configFile(this.configFile)
                .loaded(false)
                .build();
    }

    public Path configFile() {
        return configFile;
    }

    public boolean isLoaded() {
        return loaded;
    }

    public JechConfigData current() {
        return cachedData;
    }

    public ConfigDiagnostics diagnostics() {
        return diagnostics;
    }

    public void startWatching(Runnable onExternalChange) {
        if (!enableWatcher) {
            return;
        }
        synchronized (ioLock) {
            if (watcher != null) {
                return;
            }
            ConfigFileWatcher w = new ConfigFileWatcher(configFile, onExternalChange, watcherDebounceMs);
            if (Files.isRegularFile(configFile)) {
                try {
                    w.recordObservedContent(AtomicFileIO.readUtf8(configFile));
                } catch (IOException ignored) {
                }
            }
            if (w.start()) {
                watcher = w;
            }
        }
    }

    public void close() {
        synchronized (ioLock) {
            if (watcher != null) {
                watcher.close();
                watcher = null;
            }
        }
    }

    /**
     * Loads the config file from disk, migrating v1 -> v2 or healing corruption/missing fields automatically.
     */
    public JechConfigData load() {
        synchronized (ioLock) {
            List<String> warnings = new ArrayList<String>();
            boolean migrated = false;
            boolean recovered = false;
            Path backupPath = null;
            boolean needsSave = false;

            unknownTopLevel.clear();
            unknownPerSection.clear();

            JechConfigData result = JechConfigData.defaults();
            if (!Files.isRegularFile(configFile)) {
                needsSave = true;
            } else {
                String raw;
                try {
                    raw = AtomicFileIO.readUtf8(configFile);
                    if (watcher != null) {
                        watcher.recordObservedContent(raw);
                    }
                } catch (IOException e) {
                    ConfigLogger.Holder.get().error("Failed to read Fabric config file " + configFile, e);
                    warnings.add("Read error: " + e.getMessage());
                    result = JechConfigData.defaults();
                    cachedData = result;
                    loaded = true;
                    updateDiagnostics(warnings, false, false, null, System.currentTimeMillis(), diagnostics.lastSavedEpochMs());
                    return result;
                }

                if (raw.trim().isEmpty()) {
                    backupPath = AtomicFileIO.backupFile(configFile, "corrupt");
                    recovered = true;
                    needsSave = true;
                    warnings.add("Config file was empty; restored defaults");
                    ConfigLogger.Holder.get().warn("Fabric config " + configFile + " was empty; backed up to " + backupPath + " and restored defaults.");
                } else {
                    try {
                        Map<String, Object> root = JsoncParser.parseObject(raw);
                        ParseOutcome outcome = decodeRoot(root, warnings);
                        result = outcome.data;
                        migrated = outcome.migrated;
                        needsSave = outcome.needsRewrite;
                        if (migrated) {
                            ConfigLogger.Holder.get().info("Migrated legacy Fabric config " + configFile + " to schema v" + JechConfigSchema.CURRENT_SCHEMA_VERSION);
                        }
                    } catch (Exception e) {
                        backupPath = AtomicFileIO.backupFile(configFile, "corrupt");
                        recovered = true;
                        needsSave = true;
                        warnings.add("Corrupt JSON: " + e.getMessage());
                        ConfigLogger.Holder.get().error("Fabric config " + configFile + " is corrupt; backed up to " + backupPath + " and regenerating defaults.", e);
                        result = JechConfigData.defaults();
                    }
                }
            }

            cachedData = result;
            loaded = true;
            long now = System.currentTimeMillis();
            long savedMs = diagnostics.lastSavedEpochMs();
            if (needsSave) {
                if (writeLocked(result)) {
                    savedMs = System.currentTimeMillis();
                }
            }
            updateDiagnostics(warnings, migrated, recovered, backupPath, now, savedMs);
            return result;
        }
    }

    public boolean save(JechConfigData data) {
        if (data == null) {
            return false;
        }
        synchronized (ioLock) {
            cachedData = data;
            loaded = true;
            boolean ok = writeLocked(data);
            if (ok) {
                updateDiagnostics(
                        diagnostics.warnings(),
                        diagnostics.migratedFromLegacy(),
                        diagnostics.recoveredFromCorruption(),
                        diagnostics.lastBackupPath(),
                        diagnostics.lastLoadedEpochMs(),
                        System.currentTimeMillis()
                );
            }
            return ok;
        }
    }

    private boolean writeLocked(JechConfigData data) {
        Map<String, Object> root = encodeRoot(data);
        String json = JsoncWriter.writePretty(root);
        try {
            if (watcher != null) {
                watcher.recordWrittenContent(json);
            }
            AtomicFileIO.writeUtf8Atomic(configFile, json);
            return true;
        } catch (IOException e) {
            ConfigLogger.Holder.get().error("Failed to atomically write Fabric config " + configFile, e);
            return false;
        }
    }

    private ParseOutcome decodeRoot(Map<String, Object> root, List<String> warnings) {
        boolean migrated = false;
        boolean needsRewrite = false;

        Object verObj = getCaseInsensitive(root, JechConfigSchema.JSON_KEY_SCHEMA_VERSION);
        int version = parseSchemaVersion(verObj);
        if (version < JechConfigSchema.CURRENT_SCHEMA_VERSION) {
            migrated = true;
            needsRewrite = true;
        }

        // Preserve unknown top-level keys
        for (Map.Entry<String, Object> entry : root.entrySet()) {
            if (!KNOWN_TOP_KEYS.contains(entry.getKey().toLowerCase(Locale.ROOT))) {
                unknownTopLevel.put(entry.getKey(), entry.getValue());
            }
        }

        Map<String, Object> general = extractSection(root, JechConfigSchema.JSON_CAT_GENERAL, KNOWN_GENERAL_KEYS, warnings);
        Map<String, Object> extFuzzy = extractSection(root, JechConfigSchema.JSON_CAT_EXTENDED_FUZZY, KNOWN_EXT_FUZZY_KEYS, warnings);
        Map<String, Object> shuangpin = extractSection(root, JechConfigSchema.JSON_CAT_SHUANGPIN, KNOWN_SHUANGPIN_KEYS, warnings);
        Map<String, Object> ui = extractSection(root, JechConfigSchema.JSON_CAT_UI, KNOWN_UI_KEYS, warnings);
        Map<String, Object> utilities = extractSection(root, JechConfigSchema.JSON_CAT_UTILITIES, KNOWN_UTILITIES_KEYS, warnings);

        if (general.isEmpty() || extFuzzy.isEmpty() || shuangpin.isEmpty() || ui.isEmpty() || utilities.isEmpty()) {
            needsRewrite = true;
        }

        JechConfigData defaults = JechConfigData.defaults();
        JechConfigData.Builder b = JechConfigData.builder();
        MutFlag rewriteFlag = new MutFlag(needsRewrite);

        // General
        b.keyboard(readKeyboard(general, JechConfigSchema.KEY_ENUM_KEYBOARD, defaults.keyboard(), warnings, rewriteFlag));
        b.enableFZh2z(readBool(general, JechConfigSchema.KEY_ENABLE_F_ZH2Z, defaults.enableFZh2z(), warnings, rewriteFlag));
        b.enableFSh2s(readBool(general, JechConfigSchema.KEY_ENABLE_F_SH2S, defaults.enableFSh2s(), warnings, rewriteFlag));
        b.enableFCh2c(readBool(general, JechConfigSchema.KEY_ENABLE_F_CH2C, defaults.enableFCh2c(), warnings, rewriteFlag));
        b.enableFAng2an(readBool(general, JechConfigSchema.KEY_ENABLE_F_ANG2AN, defaults.enableFAng2an(), warnings, rewriteFlag));
        b.enableFIng2in(readBool(general, JechConfigSchema.KEY_ENABLE_F_ING2IN, defaults.enableFIng2in(), warnings, rewriteFlag));
        b.enableFEng2en(readBool(general, JechConfigSchema.KEY_ENABLE_F_ENG2EN, defaults.enableFEng2en(), warnings, rewriteFlag));
        b.enableFU2v(readBool(general, JechConfigSchema.KEY_ENABLE_F_U2V, defaults.enableFU2v(), warnings, rewriteFlag));
        b.enableChat(readBool(general, JechConfigSchema.KEY_ENABLE_CHAT, defaults.enableChat(), warnings, rewriteFlag));
        b.enableQuote(readBool(general, JechConfigSchema.KEY_ENABLE_QUOTE, defaults.enableQuote(), warnings, rewriteFlag));

        // Extended fuzzy
        b.enableFL2n(readBoolWithAlias(extFuzzy, JechConfigSchema.KEY_ENABLE_F_L2N, "l2n", defaults.enableFL2n(), warnings, rewriteFlag));
        b.enableFF2h(readBoolWithAlias(extFuzzy, JechConfigSchema.KEY_ENABLE_F_F2H, "f2h", defaults.enableFF2h(), warnings, rewriteFlag));
        b.enableFR2l(readBoolWithAlias(extFuzzy, JechConfigSchema.KEY_ENABLE_F_R2L, "r2l", defaults.enableFR2l(), warnings, rewriteFlag));
        b.enableFK2g(readBoolWithAlias(extFuzzy, JechConfigSchema.KEY_ENABLE_F_K2G, "k2g", defaults.enableFK2g(), warnings, rewriteFlag));
        b.enableFIang2ian(readBoolWithAlias(extFuzzy, JechConfigSchema.KEY_ENABLE_F_IANG2IAN, "iang2ian", defaults.enableFIang2ian(), warnings, rewriteFlag));
        b.enableFUang2uan(readBoolWithAlias(extFuzzy, JechConfigSchema.KEY_ENABLE_F_UANG2UAN, "uang2uan", defaults.enableFUang2uan(), warnings, rewriteFlag));
        b.polyphoneMode(readPolyphone(extFuzzy, JechConfigSchema.KEY_POLYPHONE_MODE, defaults.polyphoneMode(), warnings, rewriteFlag));

        // Shuangpin
        b.useCustomShuangpin(readBool(shuangpin, JechConfigSchema.KEY_USE_CUSTOM_SHUANGPIN, defaults.useCustomShuangpin(), warnings, rewriteFlag));
        b.activeCustomShuangpinId(readString(shuangpin, JechConfigSchema.KEY_ACTIVE_CUSTOM_SHUANGPIN_ID, defaults.activeCustomShuangpinId(), warnings, rewriteFlag));

        // UI
        String rawTheme = readString(ui, JechConfigSchema.KEY_UI_THEME_ID, defaults.uiThemeId(), warnings, rewriteFlag);
        String normTheme = JechConfigData.normalizeThemeId(rawTheme);
        if (!normTheme.equals(rawTheme)) {
            warnings.add("Unknown ui.themeId '" + rawTheme + "', reset to '" + normTheme + "'");
            rewriteFlag.value = true;
        }
        b.uiThemeId(normTheme);
        b.uiReducedMotion(readBool(ui, JechConfigSchema.KEY_UI_REDUCED_MOTION, defaults.uiReducedMotion(), warnings, rewriteFlag));
        b.uiSoundEnabled(readBool(ui, JechConfigSchema.KEY_UI_SOUND_ENABLED, defaults.uiSoundEnabled(), warnings, rewriteFlag));

        // Utilities
        b.enableVerbose(readBool(utilities, JechConfigSchema.KEY_ENABLE_VERBOSE, defaults.enableVerbose(), warnings, rewriteFlag));

        return new ParseOutcome(b.build(), migrated, rewriteFlag.value);
    }

    private Map<String, Object> encodeRoot(JechConfigData d) {
        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put(JechConfigSchema.JSON_KEY_SCHEMA_VERSION, Integer.valueOf(JechConfigSchema.CURRENT_SCHEMA_VERSION));

        Map<String, Object> general = new LinkedHashMap<String, Object>();
        general.put(JechConfigSchema.KEY_ENUM_KEYBOARD, d.keyboard().name());
        general.put(JechConfigSchema.KEY_ENABLE_F_ZH2Z, Boolean.valueOf(d.enableFZh2z()));
        general.put(JechConfigSchema.KEY_ENABLE_F_SH2S, Boolean.valueOf(d.enableFSh2s()));
        general.put(JechConfigSchema.KEY_ENABLE_F_CH2C, Boolean.valueOf(d.enableFCh2c()));
        general.put(JechConfigSchema.KEY_ENABLE_F_ANG2AN, Boolean.valueOf(d.enableFAng2an()));
        general.put(JechConfigSchema.KEY_ENABLE_F_ING2IN, Boolean.valueOf(d.enableFIng2in()));
        general.put(JechConfigSchema.KEY_ENABLE_F_ENG2EN, Boolean.valueOf(d.enableFEng2en()));
        general.put(JechConfigSchema.KEY_ENABLE_F_U2V, Boolean.valueOf(d.enableFU2v()));
        general.put(JechConfigSchema.KEY_ENABLE_CHAT, Boolean.valueOf(d.enableChat()));
        general.put(JechConfigSchema.KEY_ENABLE_QUOTE, Boolean.valueOf(d.enableQuote()));
        appendUnknown(general, JechConfigSchema.JSON_CAT_GENERAL);
        root.put(JechConfigSchema.JSON_CAT_GENERAL, general);

        Map<String, Object> extFuzzy = new LinkedHashMap<String, Object>();
        extFuzzy.put(JechConfigSchema.KEY_ENABLE_F_L2N, Boolean.valueOf(d.enableFL2n()));
        extFuzzy.put(JechConfigSchema.KEY_ENABLE_F_F2H, Boolean.valueOf(d.enableFF2h()));
        extFuzzy.put(JechConfigSchema.KEY_ENABLE_F_R2L, Boolean.valueOf(d.enableFR2l()));
        extFuzzy.put(JechConfigSchema.KEY_ENABLE_F_K2G, Boolean.valueOf(d.enableFK2g()));
        extFuzzy.put(JechConfigSchema.KEY_ENABLE_F_IANG2IAN, Boolean.valueOf(d.enableFIang2ian()));
        extFuzzy.put(JechConfigSchema.KEY_ENABLE_F_UANG2UAN, Boolean.valueOf(d.enableFUang2uan()));
        extFuzzy.put(JechConfigSchema.KEY_POLYPHONE_MODE, d.polyphoneMode().name());
        appendUnknown(extFuzzy, JechConfigSchema.JSON_CAT_EXTENDED_FUZZY);
        root.put(JechConfigSchema.JSON_CAT_EXTENDED_FUZZY, extFuzzy);

        Map<String, Object> shuangpin = new LinkedHashMap<String, Object>();
        shuangpin.put(JechConfigSchema.KEY_USE_CUSTOM_SHUANGPIN, Boolean.valueOf(d.useCustomShuangpin()));
        shuangpin.put(JechConfigSchema.KEY_ACTIVE_CUSTOM_SHUANGPIN_ID, d.activeCustomShuangpinId());
        appendUnknown(shuangpin, JechConfigSchema.JSON_CAT_SHUANGPIN);
        root.put(JechConfigSchema.JSON_CAT_SHUANGPIN, shuangpin);

        Map<String, Object> ui = new LinkedHashMap<String, Object>();
        ui.put(JechConfigSchema.KEY_UI_THEME_ID, d.uiThemeId());
        ui.put(JechConfigSchema.KEY_UI_REDUCED_MOTION, Boolean.valueOf(d.uiReducedMotion()));
        ui.put(JechConfigSchema.KEY_UI_SOUND_ENABLED, Boolean.valueOf(d.uiSoundEnabled()));
        appendUnknown(ui, JechConfigSchema.JSON_CAT_UI);
        root.put(JechConfigSchema.JSON_CAT_UI, ui);

        Map<String, Object> utilities = new LinkedHashMap<String, Object>();
        utilities.put(JechConfigSchema.KEY_ENABLE_VERBOSE, Boolean.valueOf(d.enableVerbose()));
        appendUnknown(utilities, JechConfigSchema.JSON_CAT_UTILITIES);
        root.put(JechConfigSchema.JSON_CAT_UTILITIES, utilities);

        for (Map.Entry<String, Object> entry : unknownTopLevel.entrySet()) {
            if (!root.containsKey(entry.getKey())) {
                root.put(entry.getKey(), entry.getValue());
            }
        }
        return root;
    }

    private void appendUnknown(Map<String, Object> target, String sectionName) {
        Map<String, Object> extras = unknownPerSection.get(sectionName);
        if (extras == null) {
            return;
        }
        for (Map.Entry<String, Object> entry : extras.entrySet()) {
            if (!target.containsKey(entry.getKey())) {
                target.put(entry.getKey(), entry.getValue());
            }
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> extractSection(
            Map<String, Object> root,
            String canonicalName,
            Set<String> knownKeysLower,
            List<String> warnings
    ) {
        Object val = getCaseInsensitive(root, canonicalName);
        if (val == null) {
            return new LinkedHashMap<String, Object>();
        }
        if (!(val instanceof Map)) {
            warnings.add("Section '" + canonicalName + "' was not a JSON object; using defaults");
            return new LinkedHashMap<String, Object>();
        }
        Map<String, Object> section = (Map<String, Object>) val;
        Map<String, Object> extras = new LinkedHashMap<String, Object>();
        for (Map.Entry<String, Object> entry : section.entrySet()) {
            if (!knownKeysLower.contains(entry.getKey().toLowerCase(Locale.ROOT))) {
                extras.put(entry.getKey(), entry.getValue());
            }
        }
        if (!extras.isEmpty()) {
            unknownPerSection.put(canonicalName, extras);
        }
        return section;
    }

    private static Object getCaseInsensitive(Map<String, Object> map, String key) {
        if (map.containsKey(key)) {
            return map.get(key);
        }
        String lower = key.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            if (entry.getKey().toLowerCase(Locale.ROOT).equals(lower)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static boolean hasCaseInsensitive(Map<String, Object> map, String key) {
        if (map.containsKey(key)) {
            return true;
        }
        String lower = key.toLowerCase(Locale.ROOT);
        for (String k : map.keySet()) {
            if (k.toLowerCase(Locale.ROOT).equals(lower)) {
                return true;
            }
        }
        return false;
    }

    private static int parseSchemaVersion(Object val) {
        if (val instanceof Number) {
            return ((Number) val).intValue();
        }
        if (val instanceof String) {
            try {
                return Integer.parseInt(((String) val).trim());
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }
        return 0;
    }

    private static boolean readBoolWithAlias(
            Map<String, Object> section,
            String canonicalKey,
            String aliasKey,
            boolean fallback,
            List<String> warnings,
            MutFlag rewriteFlag
    ) {
        if (hasCaseInsensitive(section, canonicalKey)) {
            return readBool(section, canonicalKey, fallback, warnings, rewriteFlag);
        }
        if (hasCaseInsensitive(section, aliasKey)) {
            rewriteFlag.value = true;
            return readBool(section, aliasKey, fallback, warnings, rewriteFlag);
        }
        rewriteFlag.value = true;
        return fallback;
    }

    private static boolean readBool(
            Map<String, Object> section,
            String key,
            boolean fallback,
            List<String> warnings,
            MutFlag rewriteFlag
    ) {
        if (!hasCaseInsensitive(section, key)) {
            rewriteFlag.value = true;
            return fallback;
        }
        if (!section.containsKey(key)) {
            // Legacy casing (e.g. EnableFZh2z -> enableFZh2z)
            rewriteFlag.value = true;
        }
        Object raw = getCaseInsensitive(section, key);
        if (raw instanceof Boolean) {
            return ((Boolean) raw).booleanValue();
        }
        if (raw instanceof String) {
            String s = ((String) raw).trim().toLowerCase(Locale.ROOT);
            rewriteFlag.value = true; // normalize stringified booleans to real booleans
            if ("true".equals(s) || "yes".equals(s) || "on".equals(s) || "1".equals(s)) {
                return true;
            }
            if ("false".equals(s) || "no".equals(s) || "off".equals(s) || "0".equals(s)) {
                return false;
            }
        }
        if (raw instanceof Number) {
            rewriteFlag.value = true;
            return ((Number) raw).intValue() != 0;
        }
        warnings.add("Invalid boolean for '" + key + "': " + raw + " (using default " + fallback + ")");
        rewriteFlag.value = true;
        return fallback;
    }

    private static String readString(
            Map<String, Object> section,
            String key,
            String fallback,
            List<String> warnings,
            MutFlag rewriteFlag
    ) {
        if (!hasCaseInsensitive(section, key)) {
            rewriteFlag.value = true;
            return fallback;
        }
        if (!section.containsKey(key)) {
            rewriteFlag.value = true;
        }
        Object raw = getCaseInsensitive(section, key);
        if (raw instanceof String) {
            return (String) raw;
        }
        if (raw == null) {
            rewriteFlag.value = true;
            return fallback;
        }
        warnings.add("Expected string for '" + key + "', got " + raw.getClass().getSimpleName() + " (using default)");
        rewriteFlag.value = true;
        return fallback;
    }

    private static KeyboardPreset readKeyboard(
            Map<String, Object> section,
            String key,
            KeyboardPreset fallback,
            List<String> warnings,
            MutFlag rewriteFlag
    ) {
        if (!hasCaseInsensitive(section, key)) {
            rewriteFlag.value = true;
            return fallback;
        }
        if (!section.containsKey(key)) {
            rewriteFlag.value = true;
        }
        Object raw = getCaseInsensitive(section, key);
        if (raw instanceof String) {
            KeyboardPreset parsed = KeyboardPreset.parseOrNull((String) raw);
            if (parsed != null) {
                if (!parsed.name().equals(raw)) {
                    rewriteFlag.value = true;
                }
                return parsed;
            }
        }
        warnings.add("Unknown keyboard preset '" + raw + "' (using default " + fallback.name() + ")");
        rewriteFlag.value = true;
        return fallback;
    }

    private static PolyphonePolicy readPolyphone(
            Map<String, Object> section,
            String key,
            PolyphonePolicy fallback,
            List<String> warnings,
            MutFlag rewriteFlag
    ) {
        if (!hasCaseInsensitive(section, key)) {
            rewriteFlag.value = true;
            return fallback;
        }
        if (!section.containsKey(key)) {
            rewriteFlag.value = true;
        }
        Object raw = getCaseInsensitive(section, key);
        if (raw instanceof String) {
            PolyphonePolicy parsed = PolyphonePolicy.parseOrNull((String) raw);
            if (parsed != null) {
                if (!parsed.name().equals(raw)) {
                    rewriteFlag.value = true;
                }
                return parsed;
            }
        }
        warnings.add("Unknown polyphoneMode '" + raw + "' (using default " + fallback.name() + ")");
        rewriteFlag.value = true;
        return fallback;
    }

    private void updateDiagnostics(
            List<String> warnings,
            boolean migrated,
            boolean recovered,
            Path backupPath,
            long loadedMs,
            long savedMs
    ) {
        this.diagnostics = ConfigDiagnostics.builder("fabric-modern-json")
                .configFile(configFile)
                .schemaVersion(JechConfigSchema.CURRENT_SCHEMA_VERSION)
                .loaded(loaded)
                .migratedFromLegacy(migrated)
                .recoveredFromCorruption(recovered)
                .lastBackupPath(backupPath)
                .warnings(warnings)
                .lastLoadedEpochMs(loadedMs)
                .lastSavedEpochMs(savedMs)
                .build();
    }

    private static final class MutFlag {
        boolean value;

        MutFlag(boolean initial) {
            this.value = initial;
        }
    }

    private static final class ParseOutcome {
        final JechConfigData data;
        final boolean migrated;
        final boolean needsRewrite;

        ParseOutcome(JechConfigData data, boolean migrated, boolean needsRewrite) {
            this.data = data;
            this.migrated = migrated;
            this.needsRewrite = needsRewrite;
        }
    }
}
