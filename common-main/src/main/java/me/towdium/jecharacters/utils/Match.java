package me.towdium.jecharacters.utils;

import dev.vfyjxf.phonin.AbbrevPolicy;
import dev.vfyjxf.phonin.MatchMode;
import dev.vfyjxf.phonin.PhonInConfig;
import dev.vfyjxf.phonin.PhonInEngine;
import dev.vfyjxf.phonin.PhoneticSpec;
import dev.vfyjxf.phonin.dict.DictionaryOverlay;
import dev.vfyjxf.phonin.fuzzy.FuzzyRules;
import dev.vfyjxf.phonin.search.TreeSearcher;
import me.towdium.jecharacters.JechConfig;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Match {
    private static final Logger LOGGER = LogManager.getLogger("Jech Match");
    private static final DictionaryOverlay JECH_OVERLAY = DictionaryOverlay.builder(PhoneticSpec.MANDARIN)
            .put('\u9FCF', "mai4")   // 钅麦
            .put('\u9FD4', "ge1")    // 钅哥
            .put('\u9FED', "ni3")    // 钅尔
            .put('\u9FEC', "tian2")  // 石田
            .put('\u9FEB', "ao4")    // 奥气
            .put('\uE900', "lu2")    // 钅卢
            .put('\uE901', "du4")    // 钅杜
            .put('\uE902', "xi3")    // 钅喜
            .put('\uE903', "bo1")    // 钅波
            .put('\uE904', "hei1")   // 钅黑
            .put('\uE906', "da2")    // 钅达
            .put('\uE907', "lun2")   // 钅仑
            .put('\uE910', "fu1")    // 钅夫
            .put('\uE912', "li4")    // 钅立
            .put("𬭛".codePointAt(0), "bo1")
            .put("𫟼".codePointAt(0), "da2")
            .put("𬭊".codePointAt(0), "du4")
            .put("𫓧".codePointAt(0), "fu1")
            .put("𬭶".codePointAt(0), "hei1")
            .put("𫟷".codePointAt(0), "li4")
            .put("𬬭".codePointAt(0), "lun2")
            .put("𬬻".codePointAt(0), "lu2")
            .put("𬭳".codePointAt(0), "xi3")
            .build();

    public static final PhonInEngine context = PhonInEngine.builder(buildConfig())
            .dictionaries(b -> b.loadClasspath(PhoneticSpec.MANDARIN)
                    .loadClasspath(PhoneticSpec.ZHUYIN)
                    .overlay(JECH_OVERLAY))
            .build();
    static final Pattern p = Pattern.compile("a");

    private static PhonInConfig buildConfig() {
        JechConfig.Spell spell = JechConfig.enumKeyboard;
        PhoneticSpec spec = spell.spec();
        PhonInConfig.Builder builder = PhonInConfig.builder(spec)
                .keyboard(spell.get())
                .abbrevPolicy(AbbrevPolicy.INITIALS);
        if (spec == PhoneticSpec.MANDARIN) {
            builder.fuzzy(FuzzyRules.ZH_Z, JechConfig.enableFZh2z)
                    .fuzzy(FuzzyRules.SH_S, JechConfig.enableFSh2s)
                    .fuzzy(FuzzyRules.CH_C, JechConfig.enableFCh2c)
                    .fuzzy(FuzzyRules.ANG_AN, JechConfig.enableFAng2an)
                    .fuzzy(FuzzyRules.ING_IN, JechConfig.enableFIng2in)
                    .fuzzy(FuzzyRules.ENG_EN, JechConfig.enableFEng2en)
                    .fuzzy(FuzzyRules.U_V, JechConfig.enableFU2v);
        } else if (spec == PhoneticSpec.ZHUYIN) {
            builder.fuzzy(FuzzyRules.ZHUYIN_ZH_Z, JechConfig.enableFZh2z)
                    .fuzzy(FuzzyRules.ZHUYIN_SH_S, JechConfig.enableFSh2s)
                    .fuzzy(FuzzyRules.ZHUYIN_CH_C, JechConfig.enableFCh2c);
        }
        return builder.build();
    }

    public static <T> TreeSearcher<T> searcher() {
        return context.newTreeSearcher(MatchMode.CONTAINS);
    }

    // Psi
    public static int rank(Object o, String s1, String s2) {
        return contains(s1, s2) ? 1 : 0;
    }

    public static String wrap(String s) {
        if (s == null) return null;
        return JechConfig.enableQuote ? '"' + s + '"' : s;
    }

    public static boolean contains(String s, CharSequence cs) {
        if (s == null || cs == null) return false;
        boolean b = context.contains(s, cs.toString());
        if (JechConfig.enableVerbose)
            LOGGER.info("contains(" + s + ',' + cs + ")->" + b);
        return b;
    }

    public static int indexOf(String s, String sub) {
        if (s == null || sub == null) return -1;
        int idx = s.indexOf(sub);
        if (idx >= 0) return idx;
        return contains(s, sub) ? 0 : -1;
    }

    public static boolean contains(CharSequence a, CharSequence b, boolean c) {
        if (a == null || b == null) return false;
        if (c) return contains(a.toString().toLowerCase(), b.toString().toLowerCase());
        else return contains(a, b);
    }

    public static boolean containsDefault(CharSequence a, CharSequence b, boolean ignoreCase, int mask, Object marker) {
        boolean effectiveIgnoreCase = (mask & 2) == 0 && ignoreCase;
        return contains(a, b, effectiveIgnoreCase);
    }

    public static boolean equals(String s, Object o) {
        boolean b = s != null && o instanceof String && context.matches(s, (String) o);
        if (JechConfig.enableVerbose)
            LOGGER.info("equals(" + s + ',' + o + ")->" + b);
        return b;
    }

    public static boolean contains(CharSequence a, CharSequence b) {
        if (a == null || b == null) return false;
        return contains(a.toString(), b);
    }

    public static Matcher matcher(Pattern test, CharSequence name) {
        if (test == null || name == null) return p.matcher("");
        boolean result;
        if ((test.flags() & Pattern.CASE_INSENSITIVE) != 0 || (test.flags() & Pattern.UNICODE_CASE) != 0) {
            result = matches(name.toString().toLowerCase(), test.toString().toLowerCase());
        } else {
            result = matches(name.toString(), test.toString());
        }
        return result ? p.matcher("a") : p.matcher("");
    }

    public static boolean matches(String s1, String s2) {
        if (s1 == null || s2 == null) return false;
        boolean start = s2.startsWith(".*");
        boolean end = s2.endsWith(".*");
        if (start && end && s2.length() < 4) end = false;
        if (start || end) s2 = s2.substring(start ? 2 : 0, s2.length() - (end ? 2 : 0));
        return contains(s1, s2);
    }

    public static boolean startsWith(String s, String prefix) {
        boolean b = s != null && prefix != null && context.begins(s, prefix);
        if (JechConfig.enableVerbose)
            LOGGER.info("startsWith(" + s + ',' + prefix + ")->" + b);
        return b;
    }

    public static boolean startsWith(String s, String prefix, int offset) {
        boolean b = s != null
                && prefix != null
                && offset >= 0
                && offset <= s.length()
                && context.begins(s.substring(offset), prefix);
        if (JechConfig.enableVerbose)
            LOGGER.info("startsWith(" + s + ',' + prefix + ',' + offset + ")->" + b);
        return b;
    }

    public static void onConfigChange() {
        context.reloadConfig(buildConfig());
    }
}
