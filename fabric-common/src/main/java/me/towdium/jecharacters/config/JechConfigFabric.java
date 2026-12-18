package me.towdium.jecharacters.config;

import me.towdium.jecharacters.utils.Match;
import net.fabricmc.loader.api.FabricLoader;

import static me.towdium.jecharacters.config.JechConfig.GENERAL;
import static me.towdium.jecharacters.config.JechConfig.UTILITIES;

public class JechConfigFabric {

    private static SimpleJsonConfig config;

    public static SimpleJsonConfig getConfig() {
        return config;
    }

    public static void register() {
        JechExtensionStorage.setConfigDir(FabricLoader.getInstance().getConfigDir());
        config = new SimpleJsonConfig();
        config.putValue(GENERAL, "EnumKeyboard", JechConfig.Spell.QUANPIN.name());
        config.putValue(GENERAL, "EnableFZh2z", true);
        config.putValue(GENERAL, "EnableFSh2s", true);
        config.putValue(GENERAL, "EnableFCh2c", true);
        config.putValue(GENERAL, "EnableFAng2an", true);
        config.putValue(GENERAL, "EnableFIng2in", true);
        config.putValue(GENERAL, "EnableFEng2en", true);
        config.putValue(GENERAL, "EnableFU2v", true);
        config.putValue(GENERAL, "EnableQuote", false);
        config.putValue(GENERAL, "EnableChat", true);
        config.putValue(UTILITIES, "EnableVerbose", false);
    }

    public static void refresh() {
        JechConfig.enumKeyboard = config.getEnumValue(GENERAL, "EnumKeyboard", JechConfig.Spell.class);
        JechConfig.enableFZh2z = config.getBoolValue(GENERAL, "EnableFZh2z", true);
        JechConfig.enableFSh2s = config.getBoolValue(GENERAL, "EnableFSh2s", true);
        JechConfig.enableFCh2c = config.getBoolValue(GENERAL, "EnableFCh2c", true);
        JechConfig.enableFAng2an = config.getBoolValue(GENERAL, "EnableFAng2an", true);
        JechConfig.enableFIng2in = config.getBoolValue(GENERAL, "EnableFIng2in", true);
        JechConfig.enableFEng2en = config.getBoolValue(GENERAL, "EnableFEng2en", true);
        JechConfig.enableFU2v = config.getBoolValue(GENERAL, "EnableFU2v", true);
        JechConfig.enableQuote = config.getBoolValue(GENERAL, "EnableQuote", false);
        JechConfig.enableChat = config.getBoolValue(GENERAL, "EnableChat", true);
        JechConfig.enableVerbose = config.getBoolValue(UTILITIES, "EnableVerbose", false);
        JechExtensionStorage.loadAllIntoConfig();
        Match.onConfigChange();
    }

    public static void loadConfig() {
        config.load();
        refresh();
        config.save();
    }

    public static void save() {
        config.setValue(GENERAL, "EnumKeyboard", JechConfig.enumKeyboard.name());
        config.setValue(GENERAL, "EnableFZh2z", JechConfig.enableFZh2z);
        config.setValue(GENERAL, "EnableFSh2s", JechConfig.enableFSh2s);
        config.setValue(GENERAL, "EnableFCh2c", JechConfig.enableFCh2c);
        config.setValue(GENERAL, "EnableFAng2an", JechConfig.enableFAng2an);
        config.setValue(GENERAL, "EnableFIng2in", JechConfig.enableFIng2in);
        config.setValue(GENERAL, "EnableFEng2en", JechConfig.enableFEng2en);
        config.setValue(GENERAL, "EnableFU2v", JechConfig.enableFU2v);
        config.setValue(GENERAL, "EnableQuote", JechConfig.enableQuote);
        config.setValue(GENERAL, "EnableChat", JechConfig.enableChat);
        config.setValue(UTILITIES, "EnableVerbose", JechConfig.enableVerbose);
        config.save();
    }

    public static void setKeyboard(JechConfig.Spell enumKeyboard) {
        JechConfig.useCustomShuangpin = false;
        JechConfig.enumKeyboard = enumKeyboard;
        JechExtensionStorage.saveAllFromConfig();
        config.setValue(GENERAL, "EnumKeyboard", enumKeyboard.name());
        config.save();
        refresh();
    }

    public static void setEnableQuote(boolean enableQuote) {
        JechConfig.enableQuote = enableQuote;
        config.setValue(GENERAL, "EnableQuote", enableQuote);
        config.save();
        refresh();
    }

    public static void setEnableVerbose(boolean enableVerbose) {
        JechConfig.enableVerbose = enableVerbose;
        config.setValue(UTILITIES, "EnableVerbose", enableVerbose);
        config.save();
        refresh();
    }

}
