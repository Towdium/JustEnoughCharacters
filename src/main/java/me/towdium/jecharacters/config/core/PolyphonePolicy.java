package me.towdium.jecharacters.config.core;

import java.util.Locale;

/**
 * Canonical multi-pronunciation (polyphone) matching policy.
 */
public enum PolyphonePolicy {
    ANY,
    PRECISE;

    public static PolyphonePolicy parseOrNull(String raw) {
        if (raw == null) {
            return null;
        }
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        if (upper.isEmpty()) {
            return null;
        }
        if ("ANY".equals(upper) || "ALL".equals(upper)) {
            return ANY;
        }
        if ("PRECISE".equals(upper) || "FIRST".equals(upper) || "STRICT".equals(upper)) {
            return PRECISE;
        }
        return null;
    }

    public static PolyphonePolicy parse(String raw, PolyphonePolicy fallback) {
        PolyphonePolicy parsed = parseOrNull(raw);
        return parsed != null ? parsed : (fallback != null ? fallback : ANY);
    }
}
