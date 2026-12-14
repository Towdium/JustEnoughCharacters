package me.towdium.jecharacters;

import dev.vfyjxf.phonin.Keyboard;
import dev.vfyjxf.phonin.PhoneticSpec;
import dev.vfyjxf.phonin.mandarin.ShuangpinKeyboard;
import dev.vfyjxf.phonin.zhuyin.DaqianKeyboard;
import org.jetbrains.annotations.Nullable;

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

    public static boolean enableVerbose;
    public static boolean enableChat;

    @Nullable
    public static Runnable reload;

    public static void tryReload() {
        if (reload != null) reload.run();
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
        ZIGUANG(PhoneticSpec.MANDARIN, ShuangpinKeyboard.ziguang());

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
