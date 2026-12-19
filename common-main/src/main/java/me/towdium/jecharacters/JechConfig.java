package me.towdium.jecharacters;

import dev.vfyjxf.phonin.Keyboard;
import dev.vfyjxf.phonin.PhoneticSpec;
import dev.vfyjxf.phonin.mandarin.ShuangpinKeyboard;
import dev.vfyjxf.phonin.zhuyin.DaqianKeyboard;
import me.towdium.jecharacters.ui.model.DictEntry;
import me.towdium.jecharacters.ui.model.JechConfigSnapshot;
import me.towdium.jecharacters.ui.model.PhraseEntry;
import me.towdium.jecharacters.ui.model.ShuangpinScheme;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class JechConfig {

    public static final String CONFIG_FILE = "jecharacters.json";
    public static final String GENERAL = "general";
    public static final String UTILITIES = "utilities";

    public static boolean enableQuote = false;

    public static Spell enumKeyboard = Spell.QUANPIN;
    public static boolean enableFZh2z = true;
    public static boolean enableFSh2s = true;
    public static boolean enableFCh2c = true;
    public static boolean enableFAng2an = true;
    public static boolean enableFIng2in = true;
    public static boolean enableFEng2en = true;
    public static boolean enableFU2v = true;

    // Extended PhonIn fuzzy rules (persisted in jecharacters-shuangpin.json)
    public static boolean enableFL2n = false;
    public static boolean enableFF2h = false;
    public static boolean enableFR2l = false;
    public static boolean enableFK2g = false;
    public static boolean enableFIang2ian = false;
    public static boolean enableFUang2uan = false;

    public static JechConfigSnapshot.PolyphoneModeOption polyphoneMode = JechConfigSnapshot.PolyphoneModeOption.ANY;

    // Custom Shuangpin schemes
    public static boolean useCustomShuangpin = false;
    public static String activeCustomShuangpinId = "";
    public static final List<ShuangpinScheme> customShuangpinSchemes = new ArrayList<ShuangpinScheme>();

    // Custom single-char & multi-char phrase dictionaries
    public static final List<DictEntry> userCharEntries = new ArrayList<DictEntry>();
    public static final List<PhraseEntry> userPhraseEntries = new ArrayList<PhraseEntry>();

    // OreUI appearance preferences
    public static String uiThemeId = "ore-dark";
    public static boolean uiReducedMotion = false;
    public static boolean uiSoundEnabled = true;

    public static boolean enableVerbose;
    public static boolean enableChat = true;

    @Nullable
    public static Runnable reload = JechConfigManager::reload;

    public static void tryReload() {
        if (reload != null) reload.run();
    }

    public static PhoneticSpec resolveActiveSpec() {
        if (useCustomShuangpin && findActiveCustomScheme() != null) {
            return PhoneticSpec.MANDARIN;
        }
        return enumKeyboard.spec();
    }

    public static Keyboard resolveActiveKeyboard() {
        if (useCustomShuangpin) {
            ShuangpinScheme custom = findActiveCustomScheme();
            if (custom != null) {
                return new CustomShuangpinKeyboard(custom);
            }
        }
        return enumKeyboard.get();
    }

    @Nullable
    public static ShuangpinScheme findActiveCustomScheme() {
        for (ShuangpinScheme scheme : customShuangpinSchemes) {
            if (scheme.id().equals(activeCustomShuangpinId)) {
                return scheme;
            }
        }
        return null;
    }

    public enum Spell {
        QUANPIN(PhoneticSpec.MANDARIN, Keyboard.IDENTITY),
        DAQIAN(PhoneticSpec.ZHUYIN, DaqianKeyboard.instance()),
        XIAOHE(PhoneticSpec.MANDARIN, ShuangpinKeyboard.flypy()),
        ZIRANMA(PhoneticSpec.MANDARIN, ShuangpinKeyboard.zrm()),
        SOUGOU(PhoneticSpec.MANDARIN, ShuangpinKeyboard.sogou()),
        GUOBIAO(PhoneticSpec.MANDARIN, ShuangpinKeyboard.guobiao()),
        MICROSOFT(PhoneticSpec.MANDARIN, ShuangpinKeyboard.mspy()),
        PINYINPP(PhoneticSpec.MANDARIN, ShuangpinKeyboard.pyjj()),
        ZIGUANG(PhoneticSpec.MANDARIN, ShuangpinKeyboard.ziguang()),
        ABC(PhoneticSpec.MANDARIN, ShuangpinKeyboard.abc());

        public final PhoneticSpec spec;
        public final Keyboard keyboard;

        Spell(PhoneticSpec spec, Keyboard keyboard) {
            this.spec = spec;
            this.keyboard = keyboard;
        }

        public PhoneticSpec spec() {
            return spec;
        }

        public Keyboard get() {
            return keyboard;
        }
    }
}
