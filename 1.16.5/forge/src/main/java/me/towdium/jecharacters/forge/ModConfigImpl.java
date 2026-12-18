package me.towdium.jecharacters.forge;

import com.google.auto.service.AutoService;
import me.towdium.jecharacters.JechConfig;
import me.towdium.jecharacters.JechConfig.Spell;
import me.towdium.jecharacters.JechExtensionStorage;
import me.towdium.jecharacters.utils.Match;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.common.ForgeConfigSpec.BooleanValue;
import net.minecraftforge.common.ForgeConfigSpec.EnumValue;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLPaths;

import static net.minecraftforge.fml.config.ModConfig.Type.COMMON;

// The SPI interface is spelled fully qualified below: this class already imports Forge's
// own net.minecraftforge.fml.config.ModConfig.
@AutoService(me.towdium.jecharacters.ModConfig.class)
@Mod.EventBusSubscriber(modid = "jecharacters", bus = Mod.EventBusSubscriber.Bus.MOD)
public class ModConfigImpl implements me.towdium.jecharacters.ModConfig {

    private static final String PATH = "jecharacters.toml";
    private static final ForgeConfigSpec common;

    static BooleanValue enableQuote;

    static EnumValue<Spell> enumKeyboard;
    static BooleanValue enableFZh2z;
    static BooleanValue enableFSh2s;
    static BooleanValue enableFCh2c;
    static BooleanValue enableFAng2an;
    static BooleanValue enableFIng2in;
    static BooleanValue enableFEng2en;
    static BooleanValue enableFU2v;

    static BooleanValue enableVerbose;
    static BooleanValue enableChat;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push("General");
        b.comment("Keyboard for the checker to use");
        enumKeyboard = b.defineEnum("enumKeyboard", JechConfig.Spell.QUANPIN);
        b.comment("Set to true to enable fuzzy spelling zh <=> z");
        enableFZh2z = b.define("enableFZh2z", JechConfig.enableFZh2z);
        b.comment("Set to true to enable fuzzy spelling sh <=> s");
        enableFSh2s = b.define("enableFSh2s", JechConfig.enableFSh2s);
        b.comment("Set to true to enable fuzzy spelling ch <=> c");
        enableFCh2c = b.define("enableFCh2c", JechConfig.enableFCh2c);
        b.comment("Set to true to enable fuzzy spelling ang <=> an");
        enableFAng2an = b.define("enableFAng2an", JechConfig.enableFAng2an);
        b.comment("Set to true to enable fuzzy spelling ing <=> in");
        enableFIng2in = b.define("enableFIng2in", JechConfig.enableFIng2in);
        b.comment("Set to true to enable fuzzy spelling eng <=> en");
        enableFEng2en = b.define("enableFEng2en", JechConfig.enableFEng2en);
        b.comment("Set to true to enable fuzzy spelling u <=> v");
        enableFU2v = b.define("enableFU2v", JechConfig.enableFU2v);
        b.comment("Set to false to disable chat message when entering world");
        enableChat = b.define("enableChat", JechConfig.enableChat);
        b.comment("Set to true to disable JEI's split for search tokens");
        enableQuote = b.define("enableQuote", JechConfig.enableQuote);
        b.pop();

        b.push("Utilities");
        b.comment("Set true to print verbose debug message");
        enableVerbose = b.define("enableVerbose", JechConfig.enableVerbose);
        b.pop();

        common = b.build();
    }

    @Override
    public void register() {
        JechExtensionStorage.setConfigDir(FMLPaths.CONFIGDIR.get());
        ModLoadingContext.get().registerConfig(COMMON, ModConfigImpl.common, FMLPaths.CONFIGDIR.get().resolve(PATH).toString());
        FMLJavaModLoadingContext.get().getModEventBus().register(ModConfigImpl.class);
    }

    @SubscribeEvent
    public static void onLoad(ModConfig.Loading event) {
        if (event.getConfig().getSpec() == ModConfigImpl.common) {
            me.towdium.jecharacters.ModConfig.INSTANCE.reload();
        }
    }

    @Override
    public void reload() {
        JechConfig.enumKeyboard = enumKeyboard.get();
        JechConfig.enableFZh2z = enableFZh2z.get();
        JechConfig.enableFSh2s = enableFSh2s.get();
        JechConfig.enableFCh2c = enableFCh2c.get();
        JechConfig.enableFAng2an = enableFAng2an.get();
        JechConfig.enableFIng2in = enableFIng2in.get();
        JechConfig.enableFEng2en = enableFEng2en.get();
        JechConfig.enableFU2v = enableFU2v.get();
        JechConfig.enableChat = enableChat.get();
        JechConfig.enableQuote = enableQuote.get();
        JechConfig.enableVerbose = enableVerbose.get();
        JechExtensionStorage.loadAllIntoConfig();
        Match.onConfigChange();
    }

    @Override
    public void save() {
        enumKeyboard.set(JechConfig.enumKeyboard);
        enableFZh2z.set(JechConfig.enableFZh2z);
        enableFSh2s.set(JechConfig.enableFSh2s);
        enableFCh2c.set(JechConfig.enableFCh2c);
        enableFAng2an.set(JechConfig.enableFAng2an);
        enableFIng2in.set(JechConfig.enableFIng2in);
        enableFEng2en.set(JechConfig.enableFEng2en);
        enableFU2v.set(JechConfig.enableFU2v);
        enableChat.set(JechConfig.enableChat);
        enableQuote.set(JechConfig.enableQuote);
        enableVerbose.set(JechConfig.enableVerbose);
        common.save();
    }
}
