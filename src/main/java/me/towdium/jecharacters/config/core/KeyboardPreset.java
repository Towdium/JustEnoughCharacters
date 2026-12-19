package me.towdium.jecharacters.config.core;

import java.util.Locale;

/**
 * Canonical built-in keyboard presets shared across all Minecraft versions and loaders.
 */
public enum KeyboardPreset {
    QUANPIN("quanpin"),
    DAQIAN("daqian"),
    XIAOHE("flypy"),
    ZIRANMA("zrm"),
    SOUGOU("sogou"),
    GUOBIAO("guobiao"),
    MICROSOFT("mspy"),
    PINYINPP("pyjj"),
    ZIGUANG("ziguang"),
    ABC("abc");

    private final String shortId;

    KeyboardPreset(String shortId) {
        this.shortId = shortId;
    }

    public String shortId() {
        return shortId;
    }

    public boolean isShuangpin() {
        return this != QUANPIN && this != DAQIAN;
    }

    /**
     * Parses a preset name case-insensitively with common aliases, returning {@code null} if unknown.
     */
    public static KeyboardPreset parseOrNull(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        String upper = trimmed.toUpperCase(Locale.ROOT);
        for (KeyboardPreset preset : values()) {
            if (preset.name().equals(upper)) {
                return preset;
            }
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if ("flypy".equals(lower) || "xiaohe".equals(lower)) return XIAOHE;
        if ("zrm".equals(lower) || "ziranma".equals(lower)) return ZIRANMA;
        if ("sogou".equals(lower) || "sougou".equals(lower)) return SOUGOU;
        if ("guobiao".equals(lower) || "gb".equals(lower)) return GUOBIAO;
        if ("mspy".equals(lower) || "microsoft".equals(lower) || "ms".equals(lower)) return MICROSOFT;
        if ("pyjj".equals(lower) || "pinyinpp".equals(lower) || "jiajia".equals(lower)) return PINYINPP;
        if ("ziguang".equals(lower) || "zg".equals(lower)) return ZIGUANG;
        if ("abc".equals(lower) || "znabc".equals(lower)) return ABC;
        if ("daqian".equals(lower) || "zhuyin".equals(lower) || "bopomofo".equals(lower)) return DAQIAN;
        if ("quanpin".equals(lower) || "pinyin".equals(lower) || "default".equals(lower)) return QUANPIN;
        return null;
    }

    public static KeyboardPreset parse(String raw, KeyboardPreset fallback) {
        KeyboardPreset parsed = parseOrNull(raw);
        return parsed != null ? parsed : (fallback != null ? fallback : QUANPIN);
    }
}
