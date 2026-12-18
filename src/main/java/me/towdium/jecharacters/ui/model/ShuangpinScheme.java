package me.towdium.jecharacters.ui.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Pure Java 8 Shuangpin keyboard layout model covering all built-in PhonIn presets and user custom layouts.
 */
public final class ShuangpinScheme {

    public enum ZeroInitialMode {
        FIRST_LETTER,
        O_PREFIX,
        CUSTOM_KEY
    }

    public static final char[] ROW_1 = {'q', 'w', 'e', 'r', 't', 'y', 'u', 'i', 'o', 'p'};
    public static final char[] ROW_2 = {'a', 's', 'd', 'f', 'g', 'h', 'j', 'k', 'l', ';'};
    public static final char[] ROW_3 = {'z', 'x', 'c', 'v', 'b', 'n', 'm'};

    public static final List<String> SPECIAL_INITIALS = Collections.unmodifiableList(Arrays.asList("zh", "ch", "sh"));

    public static final List<String> ALL_FINALS = Collections.unmodifiableList(Arrays.asList(
            "a", "o", "e", "i", "u", "v",
            "ai", "ei", "ui", "ao", "ou", "iu",
            "ie", "ue", "ve", "er",
            "an", "en", "in", "un",
            "ang", "eng", "ing", "ong",
            "ia", "ua", "uo", "iao", "ian", "uan", "iang", "uang", "iong", "uai"
    ));

    private static final List<ShuangpinScheme> BUILTINS = Collections.unmodifiableList(Arrays.asList(
            buildFlypy(),
            buildZrm(),
            buildSogou(),
            buildMspy(),
            buildPyjj(),
            buildZiguang(),
            buildGuobiao(),
            buildAbc()
    ));

    private final String id;
    private final String displayName;
    private final boolean builtin;
    private final ZeroInitialMode zeroInitialMode;
    private final char zeroInitialKey;
    private final boolean allowTwoLetterZeroInitial;
    private final Map<String, Character> initials;
    private final Map<String, Character> finals;

    public ShuangpinScheme(
            String id,
            String displayName,
            boolean builtin,
            ZeroInitialMode zeroInitialMode,
            char zeroInitialKey,
            boolean allowTwoLetterZeroInitial,
            Map<String, Character> initials,
            Map<String, Character> finals
    ) {
        this.id = Objects.requireNonNull(id, "id");
        this.displayName = Objects.requireNonNull(displayName, "displayName");
        this.builtin = builtin;
        this.zeroInitialMode = Objects.requireNonNull(zeroInitialMode, "zeroInitialMode");
        this.zeroInitialKey = Character.toLowerCase(zeroInitialKey);
        this.allowTwoLetterZeroInitial = allowTwoLetterZeroInitial;
        Map<String, Character> initCopy = new LinkedHashMap<String, Character>();
        for (Map.Entry<String, Character> e : initials.entrySet()) {
            initCopy.put(e.getKey().toLowerCase(Locale.ROOT), Character.toLowerCase(e.getValue()));
        }
        Map<String, Character> finCopy = new LinkedHashMap<String, Character>();
        for (Map.Entry<String, Character> e : finals.entrySet()) {
            finCopy.put(e.getKey().toLowerCase(Locale.ROOT), Character.toLowerCase(e.getValue()));
        }
        this.initials = Collections.unmodifiableMap(initCopy);
        this.finals = Collections.unmodifiableMap(finCopy);
    }

    public static List<ShuangpinScheme> builtinSchemes() {
        return BUILTINS;
    }

    public static ShuangpinScheme findBuiltin(String id) {
        if (id == null) {
            return BUILTINS.get(0);
        }
        String norm = id.toLowerCase(Locale.ROOT);
        for (ShuangpinScheme scheme : BUILTINS) {
            if (scheme.id.equals(norm)) {
                return scheme;
            }
        }
        return BUILTINS.get(0);
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public boolean builtin() {
        return builtin;
    }

    public ZeroInitialMode zeroInitialMode() {
        return zeroInitialMode;
    }

    public char zeroInitialKey() {
        return zeroInitialKey;
    }

    public boolean allowTwoLetterZeroInitial() {
        return allowTwoLetterZeroInitial;
    }

    public Map<String, Character> initials() {
        return initials;
    }

    public Map<String, Character> finals() {
        return finals;
    }

    public String initialForKey(char key) {
        char k = Character.toLowerCase(key);
        for (String ini : SPECIAL_INITIALS) {
            Character mapped = initials.get(ini);
            if (mapped != null && mapped == k) {
                return ini;
            }
        }
        return "";
    }

    public List<String> finalsForKey(char key) {
        char k = Character.toLowerCase(key);
        List<String> list = new ArrayList<String>();
        for (String fin : ALL_FINALS) {
            Character mapped = finals.get(fin);
            if (mapped != null && mapped == k) {
                list.add(fin);
            }
        }
        return list;
    }

    public ShuangpinScheme copyAsCustom(String newId, String newDisplayName) {
        return new ShuangpinScheme(
                newId,
                newDisplayName,
                false,
                zeroInitialMode,
                zeroInitialKey,
                allowTwoLetterZeroInitial,
                initials,
                finals
        );
    }

    public ShuangpinScheme withDisplayName(String newName) {
        return new ShuangpinScheme(id, newName, builtin, zeroInitialMode, zeroInitialKey, allowTwoLetterZeroInitial, initials, finals);
    }

    public ShuangpinScheme withZeroInitial(ZeroInitialMode mode, char key, boolean allowTwoLetter) {
        return new ShuangpinScheme(id, displayName, builtin, mode, key, allowTwoLetter, initials, finals);
    }

    public ShuangpinScheme withInitialKey(String initial, Character key) {
        Map<String, Character> next = new LinkedHashMap<String, Character>(initials);
        if (key == null) {
            next.remove(initial);
        } else {
            next.put(initial, Character.toLowerCase(key));
        }
        return new ShuangpinScheme(id, displayName, builtin, zeroInitialMode, zeroInitialKey, allowTwoLetterZeroInitial, next, finals);
    }

    public ShuangpinScheme withFinalKey(String fin, Character key) {
        Map<String, Character> next = new LinkedHashMap<String, Character>(finals);
        if (key == null) {
            next.remove(fin);
        } else {
            next.put(fin, Character.toLowerCase(key));
        }
        return new ShuangpinScheme(id, displayName, builtin, zeroInitialMode, zeroInitialKey, allowTwoLetterZeroInitial, initials, next);
    }

    public ValidationReport validate() {
        List<String> missingInitials = new ArrayList<String>();
        for (String ini : SPECIAL_INITIALS) {
            if (!initials.containsKey(ini)) {
                missingInitials.add(ini);
            }
        }
        List<String> missingFinals = new ArrayList<String>();
        for (String fin : ALL_FINALS) {
            if (!finals.containsKey(fin)) {
                missingFinals.add(fin);
            }
        }
        return new ValidationReport(missingInitials, missingFinals);
    }

    /**
     * Encodes a single tone-stripped Mandarin syllable into its primary Shuangpin 2-key code.
     */
    public String encode(String syllable) {
        if (syllable == null || syllable.isEmpty()) {
            return "";
        }
        String s = stripTone(syllable.toLowerCase(Locale.ROOT));
        if (s.isEmpty()) {
            return "";
        }

        // Split initial and final
        String ini = "";
        String fin = s;
        if (s.startsWith("zh") || s.startsWith("ch") || s.startsWith("sh")) {
            ini = s.substring(0, 2);
            fin = s.substring(2);
        } else if (isSingleInitial(s.charAt(0))) {
            ini = s.substring(0, 1);
            fin = s.substring(1);
        }

        if (ini.isEmpty()) {
            // Zero-initial syllable: a, o, e, ai, ei, ao, ou, an, en, ang, eng, er
            char firstKey;
            if (zeroInitialMode == ZeroInitialMode.O_PREFIX) {
                firstKey = 'o';
            } else if (zeroInitialMode == ZeroInitialMode.CUSTOM_KEY) {
                firstKey = zeroInitialKey;
            } else {
                firstKey = s.charAt(0);
            }
            if (s.length() == 1) {
                return "" + firstKey + s.charAt(0);
            }
            Character mapped = finals.get(s);
            if (mapped != null) {
                return "" + firstKey + mapped;
            }
            return s.length() >= 2 ? s.substring(0, 2) : s;
        }

        char iniKey;
        if (ini.length() == 2) {
            Character mappedIni = initials.get(ini);
            iniKey = mappedIni != null ? mappedIni : ini.charAt(0);
        } else {
            iniKey = ini.charAt(0);
        }

        if (fin.isEmpty()) {
            return String.valueOf(iniKey);
        }

        // Handle j/q/x/y + u/ue/uan/un spelling conventions
        String lookupFin = fin;
        if ((ini.equals("j") || ini.equals("q") || ini.equals("x") || ini.equals("y")) && fin.equals("u")) {
            lookupFin = finals.containsKey("u") ? "u" : "v";
        }
        Character mappedFin = finals.get(lookupFin);
        if (mappedFin == null && lookupFin.equals("ue")) {
            mappedFin = finals.get("ve");
        }
        if (mappedFin == null && lookupFin.equals("ve")) {
            mappedFin = finals.get("ue");
        }
        if (mappedFin == null && lookupFin.equals("v")) {
            mappedFin = finals.get("u");
        }
        if (mappedFin != null) {
            return "" + iniKey + mappedFin;
        }
        return iniKey + fin;
    }

    /**
     * Returns all accepted Shuangpin encodings for a syllable (including zero-initial variants).
     */
    public String[] encodeAll(String syllable) {
        String s = stripTone(syllable == null ? "" : syllable.toLowerCase(Locale.ROOT));
        String primary = encode(s);
        if (s.isEmpty()) {
            return new String[]{""};
        }
        Set<String> all = new LinkedHashSet<String>();
        all.add(primary);

        boolean zeroInitial = !(s.startsWith("zh") || s.startsWith("ch") || s.startsWith("sh") || isSingleInitial(s.charAt(0)));
        if (zeroInitial) {
            if (allowTwoLetterZeroInitial && s.length() == 2) {
                all.add(s);
            }
            if (zeroInitialMode == ZeroInitialMode.FIRST_LETTER && s.length() >= 2) {
                Character mapped = finals.get(s);
                if (mapped != null) {
                    all.add("o" + mapped);
                }
            }
        }
        return all.toArray(new String[0]);
    }

    public String summaryLine() {
        char zh = initials.containsKey("zh") ? initials.get("zh") : '?';
        char ch = initials.containsKey("ch") ? initials.get("ch") : '?';
        char sh = initials.containsKey("sh") ? initials.get("sh") : '?';
        String zeroTag = zeroInitialMode == ZeroInitialMode.O_PREFIX ? "o+"
                : (zeroInitialMode == ZeroInitialMode.CUSTOM_KEY ? (zeroInitialKey + "+") : "首字母");
        return "zh=" + zh + " ch=" + ch + " sh=" + sh + " · " + zeroTag;
    }

    /**
     * Minimal zero-dependency JSON serialization for clipboard export and config persistence.
     */
    public String toJson() {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        sb.append("  \"id\": \"").append(escapeJson(id)).append("\",\n");
        sb.append("  \"displayName\": \"").append(escapeJson(displayName)).append("\",\n");
        sb.append("  \"zeroInitialMode\": \"").append(zeroInitialMode.name()).append("\",\n");
        sb.append("  \"zeroInitialKey\": \"").append(zeroInitialKey).append("\",\n");
        sb.append("  \"allowTwoLetterZeroInitial\": ").append(allowTwoLetterZeroInitial).append(",\n");
        sb.append("  \"initials\": {");
        appendCharMap(sb, initials);
        sb.append("},\n");
        sb.append("  \"finals\": {");
        appendCharMap(sb, finals);
        sb.append("}\n}");
        return sb.toString();
    }

    public static ShuangpinScheme fromJson(String json) {
        if (json == null || json.trim().isEmpty()) {
            throw new IllegalArgumentException("Empty JSON");
        }
        String id = extractJsonString(json, "id", "custom");
        String displayName = extractJsonString(json, "displayName", "Custom Shuangpin");
        String modeStr = extractJsonString(json, "zeroInitialMode", ZeroInitialMode.FIRST_LETTER.name());
        ZeroInitialMode mode;
        try {
            mode = ZeroInitialMode.valueOf(modeStr);
        } catch (IllegalArgumentException e) {
            mode = ZeroInitialMode.FIRST_LETTER;
        }
        String zeroKeyStr = extractJsonString(json, "zeroInitialKey", "o");
        char zeroKey = zeroKeyStr.isEmpty() ? 'o' : zeroKeyStr.charAt(0);
        boolean allowTwo = extractJsonBoolean(json, "allowTwoLetterZeroInitial", true);

        Map<String, Character> ini = extractCharMap(json, "initials");
        Map<String, Character> fin = extractCharMap(json, "finals");
        if (ini.isEmpty() && fin.isEmpty()) {
            throw new IllegalArgumentException("Invalid Shuangpin JSON: missing initials/finals");
        }
        return new ShuangpinScheme(id, displayName, false, mode, zeroKey, allowTwo, ini, fin);
    }

    private static void appendCharMap(StringBuilder sb, Map<String, Character> map) {
        int i = 0;
        for (Map.Entry<String, Character> e : map.entrySet()) {
            if (i++ > 0) sb.append(", ");
            sb.append('"').append(escapeJson(e.getKey())).append("\": \"").append(escapeJson(String.valueOf(e.getValue()))).append('"');
        }
    }

    private static String escapeJson(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String extractJsonString(String json, String key, String def) {
        String token = "\"" + key + "\"";
        int idx = json.indexOf(token);
        if (idx < 0) return def;
        int colon = json.indexOf(':', idx + token.length());
        if (colon < 0) return def;
        int q1 = json.indexOf('"', colon + 1);
        if (q1 < 0) return def;
        StringBuilder out = new StringBuilder();
        for (int i = q1 + 1; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '\\' && i + 1 < json.length()) {
                out.append(json.charAt(++i));
            } else if (c == '"') {
                return out.toString();
            } else {
                out.append(c);
            }
        }
        return def;
    }

    private static boolean extractJsonBoolean(String json, String key, boolean def) {
        String token = "\"" + key + "\"";
        int idx = json.indexOf(token);
        if (idx < 0) return def;
        int colon = json.indexOf(':', idx + token.length());
        if (colon < 0) return def;
        String tail = json.substring(colon + 1).trim();
        if (tail.startsWith("true")) return true;
        if (tail.startsWith("false")) return false;
        return def;
    }

    private static Map<String, Character> extractCharMap(String json, String key) {
        Map<String, Character> map = new LinkedHashMap<String, Character>();
        String token = "\"" + key + "\"";
        int idx = json.indexOf(token);
        if (idx < 0) return map;
        int open = json.indexOf('{', idx + token.length());
        int close = json.indexOf('}', open + 1);
        if (open < 0 || close < 0) return map;
        String body = json.substring(open + 1, close);
        String[] entries = body.split(",");
        for (String entry : entries) {
            int c = entry.indexOf(':');
            if (c < 0) continue;
            String k = unquote(entry.substring(0, c).trim());
            String v = unquote(entry.substring(c + 1).trim());
            if (!k.isEmpty() && !v.isEmpty()) {
                map.put(k.toLowerCase(Locale.ROOT), Character.toLowerCase(v.charAt(0)));
            }
        }
        return map;
    }

    private static String unquote(String s) {
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            return s.substring(1, s.length() - 1);
        }
        return s;
    }

    private static String stripTone(String s) {
        if (!s.isEmpty()) {
            char last = s.charAt(s.length() - 1);
            if (last >= '0' && last <= '5') {
                return s.substring(0, s.length() - 1);
            }
        }
        return s;
    }

    private static boolean isSingleInitial(char c) {
        return "bpmfdtnlgkhjqxrzcsyw".indexOf(c) >= 0;
    }

    private static Map<String, Character> mapOf(Object... kv) {
        Map<String, Character> map = new LinkedHashMap<String, Character>();
        for (int i = 0; i < kv.length; i += 2) {
            map.put((String) kv[i], (Character) kv[i + 1]);
        }
        return map;
    }

    private static ShuangpinScheme buildFlypy() {
        return new ShuangpinScheme("flypy", "小鹤双拼 (Flypy)", true, ZeroInitialMode.FIRST_LETTER, 'o', true,
                mapOf("zh", 'v', "ch", 'i', "sh", 'u'),
                mapOf(
                        "a", 'a', "o", 'o', "e", 'e', "i", 'i', "u", 'u', "v", 'v',
                        "iu", 'q', "ei", 'w', "uan", 'r', "ue", 't', "ve", 't', "un", 'y', "uo", 'o', "ie", 'p',
                        "iong", 's', "ong", 's', "ai", 'd', "en", 'f', "eng", 'g', "ang", 'h', "an", 'j',
                        "uai", 'k', "ing", 'k', "uang", 'l', "iang", 'l',
                        "ou", 'z', "ia", 'x', "ua", 'x', "ao", 'c', "ui", 'v', "in", 'b', "iao", 'n', "ian", 'm', "er", 'r'
                ));
    }

    private static ShuangpinScheme buildZrm() {
        return new ShuangpinScheme("zrm", "自然码双拼 (ZRM)", true, ZeroInitialMode.FIRST_LETTER, 'o', true,
                mapOf("zh", 'v', "ch", 'i', "sh", 'u'),
                mapOf(
                        "a", 'a', "o", 'o', "e", 'e', "i", 'i', "u", 'u', "v", 'v',
                        "iu", 'q', "ia", 'w', "ua", 'w', "uan", 'r', "er", 'r', "ue", 't', "ve", 't',
                        "uai", 'y', "ing", 'y', "uo", 'o', "un", 'p',
                        "iong", 's', "ong", 's', "iang", 'd', "uang", 'd', "en", 'f', "eng", 'g', "ang", 'h', "an", 'j', "ao", 'k', "ai", 'l',
                        "ei", 'z', "ie", 'x', "iao", 'c', "ui", 'v', "ou", 'b', "in", 'n', "ian", 'm'
                ));
    }

    private static ShuangpinScheme buildSogou() {
        return new ShuangpinScheme("sogou", "搜狗双拼 (Sogou)", true, ZeroInitialMode.O_PREFIX, 'o', true,
                mapOf("zh", 'v', "ch", 'i', "sh", 'u'),
                mapOf(
                        "a", 'a', "o", 'o', "e", 'e', "i", 'i', "u", 'u', "v", 'v',
                        "iu", 'q', "ia", 'w', "ua", 'w', "uan", 'r', "er", 'r', "ue", 't', "ve", 't',
                        "uai", 'y', "ing", 'y', "uo", 'o', "un", 'p',
                        "iong", 's', "ong", 's', "iang", 'd', "uang", 'd', "en", 'f', "eng", 'g', "ang", 'h', "an", 'j', "ao", 'k', "ai", 'l',
                        "ei", 'z', "ie", 'x', "iao", 'c', "ui", 'v', "ou", 'b', "in", 'n', "ian", 'm'
                ));
    }

    private static ShuangpinScheme buildMspy() {
        return new ShuangpinScheme("mspy", "微软双拼 (MSPY)", true, ZeroInitialMode.O_PREFIX, 'o', false,
                mapOf("zh", 'v', "ch", 'i', "sh", 'u'),
                mapOf(
                        "a", 'a', "o", 'o', "e", 'e', "i", 'i', "u", 'u', "v", 'y',
                        "iu", 'q', "ia", 'w', "ua", 'w', "uan", 'r', "er", 'r', "ue", 'v', "ve", 'v',
                        "uai", 'y', "uo", 'o', "un", 'p',
                        "iong", 's', "ong", 's', "iang", 'd', "uang", 'd', "en", 'f', "eng", 'g', "ang", 'h', "an", 'j', "ao", 'k', "ai", 'l', "ing", ';',
                        "ei", 'z', "ie", 'x', "iao", 'c', "ui", 'v', "ou", 'b', "in", 'n', "ian", 'm'
                ));
    }

    private static ShuangpinScheme buildPyjj() {
        return new ShuangpinScheme("pyjj", "拼音加加 (PYJJ)", true, ZeroInitialMode.O_PREFIX, 'o', false,
                mapOf("zh", 'v', "ch", 'u', "sh", 'i'),
                mapOf(
                        "a", 'a', "o", 'o', "e", 'e', "i", 'i', "u", 'u', "v", 'v',
                        "ing", 'q', "er", 'q', "ei", 'w', "en", 'r', "eng", 't', "iong", 'y', "ong", 'y', "uo", 'o', "ou", 'p',
                        "ai", 's', "ao", 'd', "an", 'f', "ang", 'g', "iang", 'h', "uang", 'h', "ian", 'j', "iao", 'k', "in", 'l',
                        "un", 'z', "uai", 'x', "ue", 'x', "ve", 'x', "uan", 'c', "ui", 'v', "ia", 'b', "ua", 'b', "iu", 'n', "ie", 'm'
                ));
    }

    private static ShuangpinScheme buildZiguang() {
        return new ShuangpinScheme("ziguang", "紫光双拼 (Ziguang)", true, ZeroInitialMode.O_PREFIX, 'o', false,
                mapOf("zh", 'u', "ch", 'a', "sh", 'i'),
                mapOf(
                        "a", 'a', "o", 'o', "e", 'e', "i", 'i', "u", 'u', "v", 'v',
                        "ao", 'q', "en", 'w', "an", 'r', "eng", 't', "in", 'y', "uai", 'y', "uo", 'o', "ai", 'p',
                        "ang", 's', "ie", 'd', "ian", 'f', "iang", 'g', "uang", 'g', "ong", 'h', "iong", 'h', "er", 'j', "iu", 'j', "ei", 'k', "uan", 'l',
                        "ou", 'z', "ia", 'x', "ua", 'x', "ing", 'b', "iao", 'b', "ui", 'n', "ue", 'n', "ve", 'n', "un", 'm'
                ));
    }

    private static ShuangpinScheme buildGuobiao() {
        return new ShuangpinScheme("guobiao", "国标双拼 (Guobiao)", true, ZeroInitialMode.O_PREFIX, 'o', true,
                mapOf("zh", 'v', "ch", 'i', "sh", 'u'),
                mapOf(
                        "a", 'a', "o", 'o', "e", 'e', "i", 'i', "u", 'u', "v", 'v',
                        "iu", 'q', "ia", 'w', "ua", 'w', "uan", 'r', "er", 'r', "ue", 't', "ve", 't',
                        "uai", 'y', "ing", 'y', "uo", 'o', "un", 'p',
                        "iong", 's', "ong", 's', "iang", 'd', "uang", 'd', "en", 'f', "eng", 'g', "ang", 'h', "an", 'j', "ao", 'k', "ai", 'l',
                        "ei", 'z', "ie", 'x', "iao", 'c', "ui", 'v', "ou", 'b', "in", 'n', "ian", 'm'
                ));
    }

    private static ShuangpinScheme buildAbc() {
        return new ShuangpinScheme("abc", "智能 ABC (ABC)", true, ZeroInitialMode.O_PREFIX, 'o', false,
                mapOf("zh", 'a', "ch", 'e', "sh", 'v'),
                mapOf(
                        "a", 'a', "o", 'o', "e", 'e', "i", 'i', "u", 'u', "v", 'v',
                        "ei", 'q', "ian", 'w', "iu", 'r', "er", 'r', "iang", 't', "uang", 't', "ing", 'y', "uo", 'o', "uan", 'p',
                        "ong", 's', "iong", 's', "ia", 'd', "ua", 'd', "en", 'f', "eng", 'g', "ang", 'h', "an", 'j', "ao", 'k', "ai", 'l',
                        "iao", 'z', "ie", 'x', "in", 'c', "uai", 'c', "ou", 'b', "un", 'n', "ue", 'm', "ve", 'm', "ui", 'm'
                ));
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ShuangpinScheme)) return false;
        ShuangpinScheme other = (ShuangpinScheme) o;
        return builtin == other.builtin
                && zeroInitialKey == other.zeroInitialKey
                && allowTwoLetterZeroInitial == other.allowTwoLetterZeroInitial
                && id.equals(other.id)
                && displayName.equals(other.displayName)
                && zeroInitialMode == other.zeroInitialMode
                && initials.equals(other.initials)
                && finals.equals(other.finals);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, displayName, builtin, zeroInitialMode, zeroInitialKey, allowTwoLetterZeroInitial, initials, finals);
    }

    public static final class ValidationReport {
        private final List<String> missingInitials;
        private final List<String> missingFinals;

        public ValidationReport(List<String> missingInitials, List<String> missingFinals) {
            this.missingInitials = Collections.unmodifiableList(missingInitials);
            this.missingFinals = Collections.unmodifiableList(missingFinals);
        }

        public List<String> missingInitials() {
            return missingInitials;
        }

        public List<String> missingFinals() {
            return missingFinals;
        }

        public boolean isComplete() {
            return missingInitials.isEmpty() && missingFinals.isEmpty();
        }
    }
}
