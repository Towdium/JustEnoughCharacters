package me.towdium.jecharacters.config.core;

/**
 * Single source of truth for JECH configuration categories, canonical keys, legacy aliases,
 * defaults, and human-readable comments shared across Forge, NeoForge, and Fabric backends.
 */
public final class JechConfigSchema {

    public static final int CURRENT_SCHEMA_VERSION = 2;

    // Canonical TOML (Forge/NeoForge) category names (preserve exact legacy casing for backwards compat)
    public static final String TOML_CAT_GENERAL = "General";
    public static final String TOML_CAT_EXTENDED_FUZZY = "ExtendedFuzzy";
    public static final String TOML_CAT_SHUANGPIN = "Shuangpin";
    public static final String TOML_CAT_UI = "Ui";
    public static final String TOML_CAT_UTILITIES = "Utilities";

    // Canonical JSON (Fabric v2) category names
    public static final String JSON_KEY_SCHEMA_VERSION = "schemaVersion";
    public static final String JSON_CAT_GENERAL = "general";
    public static final String JSON_CAT_EXTENDED_FUZZY = "extendedFuzzy";
    public static final String JSON_CAT_SHUANGPIN = "shuangpin";
    public static final String JSON_CAT_UI = "ui";
    public static final String JSON_CAT_UTILITIES = "utilities";

    // Canonical keys (shared by Forge/NeoForge TOML and Fabric JSON v2)
    public static final String KEY_ENUM_KEYBOARD = "enumKeyboard";
    public static final String KEY_ENABLE_F_ZH2Z = "enableFZh2z";
    public static final String KEY_ENABLE_F_SH2S = "enableFSh2s";
    public static final String KEY_ENABLE_F_CH2C = "enableFCh2c";
    public static final String KEY_ENABLE_F_ANG2AN = "enableFAng2an";
    public static final String KEY_ENABLE_F_ING2IN = "enableFIng2in";
    public static final String KEY_ENABLE_F_ENG2EN = "enableFEng2en";
    public static final String KEY_ENABLE_F_U2V = "enableFU2v";
    public static final String KEY_ENABLE_CHAT = "enableChat";
    public static final String KEY_ENABLE_QUOTE = "enableQuote";

    public static final String KEY_ENABLE_F_L2N = "enableFL2n";
    public static final String KEY_ENABLE_F_F2H = "enableFF2h";
    public static final String KEY_ENABLE_F_R2L = "enableFR2l";
    public static final String KEY_ENABLE_F_K2G = "enableFK2g";
    public static final String KEY_ENABLE_F_IANG2IAN = "enableFIang2ian";
    public static final String KEY_ENABLE_F_UANG2UAN = "enableFUang2uan";
    public static final String KEY_POLYPHONE_MODE = "polyphoneMode";

    public static final String KEY_USE_CUSTOM_SHUANGPIN = "useCustomShuangpin";
    public static final String KEY_ACTIVE_CUSTOM_SHUANGPIN_ID = "activeCustomShuangpinId";

    public static final String KEY_UI_THEME_ID = "themeId";
    public static final String KEY_UI_REDUCED_MOTION = "reducedMotion";
    public static final String KEY_UI_SOUND_ENABLED = "soundEnabled";

    public static final String KEY_ENABLE_VERBOSE = "enableVerbose";

    // Human-readable comments shared by ForgeConfigSpec, ModConfigSpec, and JSONC writer
    public static final String COMMENT_ENUM_KEYBOARD = "Keyboard for the checker to use";
    public static final String COMMENT_F_ZH2Z = "Set to true to enable fuzzy spelling zh <=> z";
    public static final String COMMENT_F_SH2S = "Set to true to enable fuzzy spelling sh <=> s";
    public static final String COMMENT_F_CH2C = "Set to true to enable fuzzy spelling ch <=> c";
    public static final String COMMENT_F_ANG2AN = "Set to true to enable fuzzy spelling ang <=> an";
    public static final String COMMENT_F_ING2IN = "Set to true to enable fuzzy spelling ing <=> in";
    public static final String COMMENT_F_ENG2EN = "Set to true to enable fuzzy spelling eng <=> en";
    public static final String COMMENT_F_U2V = "Set to true to enable fuzzy spelling u <=> v";
    public static final String COMMENT_ENABLE_CHAT = "Set to false to disable chat message when entering world";
    public static final String COMMENT_ENABLE_QUOTE = "Set to true to disable JEI's split for search tokens";

    public static final String COMMENT_F_L2N = "Set to true to enable extended fuzzy spelling l <=> n";
    public static final String COMMENT_F_F2H = "Set to true to enable extended fuzzy spelling f <=> h";
    public static final String COMMENT_F_R2L = "Set to true to enable extended fuzzy spelling r <=> l";
    public static final String COMMENT_F_K2G = "Set to true to enable extended fuzzy spelling k <=> g";
    public static final String COMMENT_F_IANG2IAN = "Set to true to enable extended fuzzy spelling iang <=> ian";
    public static final String COMMENT_F_UANG2UAN = "Set to true to enable extended fuzzy spelling uang <=> uan";
    public static final String COMMENT_POLYPHONE_MODE = "Polyphone matching policy: ANY or PRECISE";

    public static final String COMMENT_USE_CUSTOM_SHUANGPIN = "Set to true to use a custom Shuangpin layout defined in jecharacters-shuangpin.json";
    public static final String COMMENT_ACTIVE_CUSTOM_SHUANGPIN_ID = "Active custom Shuangpin layout ID from jecharacters-shuangpin.json";

    public static final String COMMENT_UI_THEME_ID = "OreUI theme identifier: ore-dark or ore-light";
    public static final String COMMENT_UI_REDUCED_MOTION = "Disable smooth UI animations for reduced motion";
    public static final String COMMENT_UI_SOUND_ENABLED = "Play UI feedback sounds in the JECH config screen";

    public static final String COMMENT_ENABLE_VERBOSE = "Set true to print verbose debug message";

    private JechConfigSchema() {
    }
}
