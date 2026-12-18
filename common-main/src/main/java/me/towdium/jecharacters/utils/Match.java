package me.towdium.jecharacters.utils;

import dev.vfyjxf.phonin.AbbrevPolicy;
import dev.vfyjxf.phonin.Keyboard;
import dev.vfyjxf.phonin.MatchMode;
import dev.vfyjxf.phonin.PhonInConfig;
import dev.vfyjxf.phonin.PhonInEngine;
import dev.vfyjxf.phonin.PhoneticSpec;
import dev.vfyjxf.phonin.PolyphoneMode;
import dev.vfyjxf.phonin.dict.CharEntry;
import dev.vfyjxf.phonin.dict.DictionaryOverlay;
import dev.vfyjxf.phonin.dict.DictionaryStack;
import dev.vfyjxf.phonin.dict.PolyphoneTable;
import dev.vfyjxf.phonin.dict.Reading;
import dev.vfyjxf.phonin.fuzzy.FuzzyRules;
import dev.vfyjxf.phonin.mandarin.ShuangpinKeyboard;
import dev.vfyjxf.phonin.search.TreeSearcher;
import dev.vfyjxf.phonin.zhuyin.DaqianKeyboard;
import me.towdium.jecharacters.CustomShuangpinKeyboard;
import me.towdium.jecharacters.JechConfig;
import me.towdium.jecharacters.ui.model.DictEntry;
import me.towdium.jecharacters.ui.model.JechConfigSnapshot;
import me.towdium.jecharacters.ui.model.PhraseEntry;
import me.towdium.jecharacters.ui.model.ShuangpinScheme;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Match {
    private static final Logger LOGGER = LogManager.getLogger("Jech Match");
    private static final List<DictEntry> BUILTIN_OVERLAY_ENTRIES = buildBuiltinEntries();
    private static final DictionaryOverlay JECH_OVERLAY = buildBuiltinOverlay();

    public static final PhonInEngine context = PhonInEngine.builder(buildConfig())
            .dictionaries(Match::populateDictionaryStack)
            .build();
    static final Pattern p = Pattern.compile("a");

    private static List<DictEntry> buildBuiltinEntries() {
        List<DictEntry> list = new ArrayList<DictEntry>();
        list.add(new DictEntry("\u9FCF", Collections.singletonList("mai4"), true));   // 钅麦
        list.add(new DictEntry("\u9FD4", Collections.singletonList("ge1"), true));    // 钅哥
        list.add(new DictEntry("\u9FED", Collections.singletonList("ni3"), true));    // 钅尔
        list.add(new DictEntry("\u9FEC", Collections.singletonList("tian2"), true));  // 石田
        list.add(new DictEntry("\u9FEB", Collections.singletonList("ao4"), true));    // 奥气
        list.add(new DictEntry("\uE900", Collections.singletonList("lu2"), true));    // 钅卢
        list.add(new DictEntry("\uE901", Collections.singletonList("du4"), true));    // 钅杜
        list.add(new DictEntry("\uE902", Collections.singletonList("xi3"), true));    // 钅喜
        list.add(new DictEntry("\uE903", Collections.singletonList("bo1"), true));    // 钅波
        list.add(new DictEntry("\uE904", Collections.singletonList("hei1"), true));   // 钅黑
        list.add(new DictEntry("\uE906", Collections.singletonList("da2"), true));    // 钅达
        list.add(new DictEntry("\uE907", Collections.singletonList("lun2"), true));   // 钅仑
        list.add(new DictEntry("\uE910", Collections.singletonList("fu1"), true));    // 钅夫
        list.add(new DictEntry("\uE912", Collections.singletonList("li4"), true));    // 钅立
        list.add(new DictEntry("𬭛", Collections.singletonList("bo1"), true));
        list.add(new DictEntry("𫟼", Collections.singletonList("da2"), true));
        list.add(new DictEntry("𬭊", Collections.singletonList("du4"), true));
        list.add(new DictEntry("𫓧", Collections.singletonList("fu1"), true));
        list.add(new DictEntry("𬭶", Collections.singletonList("hei1"), true));
        list.add(new DictEntry("𫟷", Collections.singletonList("li4"), true));
        list.add(new DictEntry("𬬭", Collections.singletonList("lun2"), true));
        list.add(new DictEntry("𬬻", Collections.singletonList("lu2"), true));
        list.add(new DictEntry("𬭳", Collections.singletonList("xi3"), true));
        return Collections.unmodifiableList(list);
    }

    private static DictionaryOverlay buildBuiltinOverlay() {
        DictionaryOverlay.Builder b = DictionaryOverlay.builder(PhoneticSpec.MANDARIN);
        for (DictEntry entry : BUILTIN_OVERLAY_ENTRIES) {
            int cp = entry.character().codePointAt(0);
            b.put(cp, entry.readings().toArray(new String[0]));
        }
        return b.build();
    }

    public static List<DictEntry> builtinOverlayEntries() {
        return BUILTIN_OVERLAY_ENTRIES;
    }

    private static void populateDictionaryStack(DictionaryStack.Builder b) {
        populateDictionaryStack(b, JechConfig.userCharEntries, JechConfig.userPhraseEntries);
    }

    private static void populateDictionaryStack(
            DictionaryStack.Builder b,
            List<DictEntry> userChars,
            List<PhraseEntry> userPhrases
    ) {
        b.loadClasspath(PhoneticSpec.MANDARIN)
                .loadClasspath(PhoneticSpec.ZHUYIN)
                .overlay(JECH_OVERLAY);

        if (userChars != null && !userChars.isEmpty()) {
            DictionaryOverlay.Builder userOverlay = DictionaryOverlay.builder(PhoneticSpec.MANDARIN);
            boolean hasAny = false;
            for (DictEntry e : userChars) {
                if (e.builtin() || e.character().isEmpty() || e.readings().isEmpty()) {
                    continue;
                }
                int cp = e.character().codePointAt(0);
                userOverlay.put(cp, e.readings().toArray(new String[0]));
                hasAny = true;
            }
            if (hasAny) {
                b.overlay(userOverlay.build());
            }
        }

        if (userPhrases != null && !userPhrases.isEmpty()) {
            PolyphoneTable.Builder pt = PolyphoneTable.builder(PhoneticSpec.MANDARIN);
            boolean hasAny = false;
            for (PhraseEntry e : userPhrases) {
                if (e.builtin() || e.phrase().isEmpty() || e.readings().size() != e.charCount()) {
                    continue;
                }
                pt.add(e.phrase(), e.readings().toArray(new String[0]));
                hasAny = true;
            }
            if (hasAny) {
                b.overlayPolyphoneTable(PhoneticSpec.MANDARIN, pt.build());
            }
        }
    }

    private static PhonInConfig buildConfig() {
        PhoneticSpec spec = JechConfig.resolveActiveSpec();
        Keyboard keyboard = JechConfig.resolveActiveKeyboard();
        PhonInConfig.Builder builder = PhonInConfig.builder(spec)
                .keyboard(keyboard)
                .abbrevPolicy(AbbrevPolicy.INITIALS)
                .polyphoneMode(toPhoninPolyphoneMode(JechConfig.polyphoneMode));
        if (spec == PhoneticSpec.MANDARIN) {
            builder.fuzzy(FuzzyRules.ZH_Z, JechConfig.enableFZh2z)
                    .fuzzy(FuzzyRules.SH_S, JechConfig.enableFSh2s)
                    .fuzzy(FuzzyRules.CH_C, JechConfig.enableFCh2c)
                    .fuzzy(FuzzyRules.ANG_AN, JechConfig.enableFAng2an)
                    .fuzzy(FuzzyRules.ING_IN, JechConfig.enableFIng2in)
                    .fuzzy(FuzzyRules.ENG_EN, JechConfig.enableFEng2en)
                    .fuzzy(FuzzyRules.U_V, JechConfig.enableFU2v)
                    .fuzzy(FuzzyRules.L_N, JechConfig.enableFL2n)
                    .fuzzy(FuzzyRules.F_H, JechConfig.enableFF2h)
                    .fuzzy(FuzzyRules.R_L, JechConfig.enableFR2l)
                    .fuzzy(FuzzyRules.K_G, JechConfig.enableFK2g)
                    .fuzzy(FuzzyRules.IANG_IAN, JechConfig.enableFIang2ian)
                    .fuzzy(FuzzyRules.UANG_UAN, JechConfig.enableFUang2uan);
        } else if (spec == PhoneticSpec.ZHUYIN) {
            builder.fuzzy(FuzzyRules.ZHUYIN_ZH_Z, JechConfig.enableFZh2z)
                    .fuzzy(FuzzyRules.ZHUYIN_SH_S, JechConfig.enableFSh2s)
                    .fuzzy(FuzzyRules.ZHUYIN_CH_C, JechConfig.enableFCh2c);
        }
        return builder.build();
    }

    public static PhonInEngine createPreviewEngine(JechConfigSnapshot draft) {
        PhoneticSpec spec = draft.keyboardMode == JechConfigSnapshot.KeyboardMode.DAQIAN
                ? PhoneticSpec.ZHUYIN
                : PhoneticSpec.MANDARIN;
        Keyboard kb = resolveKeyboardForDraft(draft);
        PhonInConfig.Builder cfg = PhonInConfig.builder(spec)
                .keyboard(kb)
                .abbrevPolicy(AbbrevPolicy.INITIALS)
                .polyphoneMode(toPhoninPolyphoneMode(draft.polyphoneMode));
        if (spec == PhoneticSpec.MANDARIN) {
            cfg.fuzzy(FuzzyRules.ZH_Z, draft.fuzzyZh2z)
                    .fuzzy(FuzzyRules.SH_S, draft.fuzzySh2s)
                    .fuzzy(FuzzyRules.CH_C, draft.fuzzyCh2c)
                    .fuzzy(FuzzyRules.ANG_AN, draft.fuzzyAng2an)
                    .fuzzy(FuzzyRules.ING_IN, draft.fuzzyIng2in)
                    .fuzzy(FuzzyRules.ENG_EN, draft.fuzzyEng2en)
                    .fuzzy(FuzzyRules.U_V, draft.fuzzyU2v)
                    .fuzzy(FuzzyRules.L_N, draft.fuzzyL2n)
                    .fuzzy(FuzzyRules.F_H, draft.fuzzyF2h)
                    .fuzzy(FuzzyRules.R_L, draft.fuzzyR2l)
                    .fuzzy(FuzzyRules.K_G, draft.fuzzyK2g)
                    .fuzzy(FuzzyRules.IANG_IAN, draft.fuzzyIang2ian)
                    .fuzzy(FuzzyRules.UANG_UAN, draft.fuzzyUang2uan);
        } else {
            cfg.fuzzy(FuzzyRules.ZHUYIN_ZH_Z, draft.fuzzyZh2z)
                    .fuzzy(FuzzyRules.ZHUYIN_SH_S, draft.fuzzySh2s)
                    .fuzzy(FuzzyRules.ZHUYIN_CH_C, draft.fuzzyCh2c);
        }
        return PhonInEngine.builder(cfg.build())
                .dictionaries(b -> populateDictionaryStack(b, draft.charEntries, draft.phraseEntries))
                .build();
    }

    public static String encodePreview(PhonInEngine engine, String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        PhoneticSpec spec = engine.config().spec();
        Keyboard kb = engine.config().keyboard();
        DictionaryStack stack = engine.dictionaries();
        int[] cps = text.codePoints().toArray();

        String[] segmented = null;
        PolyphoneTable pt = stack.polyphoneTable(spec);
        if (pt != null && !pt.isEmpty()) {
            segmented = pt.segment(cps);
        }

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cps.length; i++) {
            String reading = null;
            if (segmented != null && i < segmented.length && segmented[i] != null) {
                reading = segmented[i];
            } else {
                CharEntry entry = stack.charEntry(spec, cps[i]);
                if (entry != null && !entry.isEmpty()) {
                    Reading first = entry.readingsArray()[0];
                    reading = first.syllable;
                }
            }
            if (reading != null) {
                sb.append(kb.encode(reading));
            } else {
                sb.appendCodePoint(cps[i]);
            }
        }
        return sb.toString();
    }

    private static Keyboard resolveKeyboardForDraft(JechConfigSnapshot draft) {
        if (draft.keyboardMode == JechConfigSnapshot.KeyboardMode.QUANPIN) {
            return Keyboard.IDENTITY;
        }
        if (draft.keyboardMode == JechConfigSnapshot.KeyboardMode.DAQIAN) {
            return DaqianKeyboard.instance();
        }
        ShuangpinScheme scheme = draft.resolveActiveShuangpin();
        if (scheme.builtin()) {
            return ShuangpinKeyboard.of(scheme.id());
        }
        return new CustomShuangpinKeyboard(scheme);
    }

    private static PolyphoneMode toPhoninPolyphoneMode(JechConfigSnapshot.PolyphoneModeOption opt) {
        return opt == JechConfigSnapshot.PolyphoneModeOption.PRECISE ? PolyphoneMode.PRECISE : PolyphoneMode.ANY;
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
        DictionaryStack.Builder stackBuilder = DictionaryStack.builder();
        populateDictionaryStack(stackBuilder);
        context.reload(buildConfig(), stackBuilder.build());
    }
}
