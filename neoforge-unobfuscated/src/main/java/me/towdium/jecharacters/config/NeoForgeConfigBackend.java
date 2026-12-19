package me.towdium.jecharacters.config;

import com.google.auto.service.AutoService;
import me.towdium.jecharacters.config.core.ConfigDiagnostics;
import me.towdium.jecharacters.config.core.ConfigLogger;
import me.towdium.jecharacters.config.core.JechConfigData;
import me.towdium.jecharacters.config.core.JechConfigSchema;
import me.towdium.jecharacters.config.core.KeyboardPreset;
import me.towdium.jecharacters.config.core.PolyphonePolicy;
import me.towdium.jecharacters.config.spi.ConfigBackend;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.ConfigValue;
import net.neoforged.neoforge.common.ModConfigSpec.EnumValue;

import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Native NeoForge {@link ModConfigSpec} SPI backend for {@link ConfigBackend}.
 */
@AutoService(ConfigBackend.class)
public final class NeoForgeConfigBackend implements ConfigBackend {

    private static volatile IEventBus boundModBus;
    private static volatile ModContainer boundModContainer;
    private static volatile NeoForgeConfigBackend activeInstance;

    private static final ModConfigSpec SPEC;

    private static final EnumValue<KeyboardPreset> ENUM_KEYBOARD;
    private static final BooleanValue ENABLE_F_ZH2Z;
    private static final BooleanValue ENABLE_F_SH2S;
    private static final BooleanValue ENABLE_F_CH2C;
    private static final BooleanValue ENABLE_F_ANG2AN;
    private static final BooleanValue ENABLE_F_ING2IN;
    private static final BooleanValue ENABLE_F_ENG2EN;
    private static final BooleanValue ENABLE_F_U2V;
    private static final BooleanValue ENABLE_CHAT;
    private static final BooleanValue ENABLE_QUOTE;

    private static final BooleanValue ENABLE_F_L2N;
    private static final BooleanValue ENABLE_F_F2H;
    private static final BooleanValue ENABLE_F_R2L;
    private static final BooleanValue ENABLE_F_K2G;
    private static final BooleanValue ENABLE_F_IANG2IAN;
    private static final BooleanValue ENABLE_F_UANG2UAN;
    private static final EnumValue<PolyphonePolicy> POLYPHONE_MODE;

    private static final BooleanValue USE_CUSTOM_SHUANGPIN;
    private static final ConfigValue<String> ACTIVE_CUSTOM_SHUANGPIN_ID;

    private static final ConfigValue<String> UI_THEME_ID;
    private static final BooleanValue UI_REDUCED_MOTION;
    private static final BooleanValue UI_SOUND_ENABLED;

    private static final BooleanValue ENABLE_VERBOSE;

    static {
        JechConfigData def = JechConfigData.defaults();
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.push(JechConfigSchema.TOML_CAT_GENERAL);
        ENUM_KEYBOARD = b.comment(JechConfigSchema.COMMENT_ENUM_KEYBOARD)
                .defineEnum(JechConfigSchema.KEY_ENUM_KEYBOARD, def.keyboard());
        ENABLE_F_ZH2Z = b.comment(JechConfigSchema.COMMENT_F_ZH2Z)
                .define(JechConfigSchema.KEY_ENABLE_F_ZH2Z, def.enableFZh2z());
        ENABLE_F_SH2S = b.comment(JechConfigSchema.COMMENT_F_SH2S)
                .define(JechConfigSchema.KEY_ENABLE_F_SH2S, def.enableFSh2s());
        ENABLE_F_CH2C = b.comment(JechConfigSchema.COMMENT_F_CH2C)
                .define(JechConfigSchema.KEY_ENABLE_F_CH2C, def.enableFCh2c());
        ENABLE_F_ANG2AN = b.comment(JechConfigSchema.COMMENT_F_ANG2AN)
                .define(JechConfigSchema.KEY_ENABLE_F_ANG2AN, def.enableFAng2an());
        ENABLE_F_ING2IN = b.comment(JechConfigSchema.COMMENT_F_ING2IN)
                .define(JechConfigSchema.KEY_ENABLE_F_ING2IN, def.enableFIng2in());
        ENABLE_F_ENG2EN = b.comment(JechConfigSchema.COMMENT_F_ENG2EN)
                .define(JechConfigSchema.KEY_ENABLE_F_ENG2EN, def.enableFEng2en());
        ENABLE_F_U2V = b.comment(JechConfigSchema.COMMENT_F_U2V)
                .define(JechConfigSchema.KEY_ENABLE_F_U2V, def.enableFU2v());
        ENABLE_CHAT = b.comment(JechConfigSchema.COMMENT_ENABLE_CHAT)
                .define(JechConfigSchema.KEY_ENABLE_CHAT, def.enableChat());
        ENABLE_QUOTE = b.comment(JechConfigSchema.COMMENT_ENABLE_QUOTE)
                .define(JechConfigSchema.KEY_ENABLE_QUOTE, def.enableQuote());
        b.pop();

        b.push(JechConfigSchema.TOML_CAT_EXTENDED_FUZZY);
        ENABLE_F_L2N = b.comment(JechConfigSchema.COMMENT_F_L2N)
                .define(JechConfigSchema.KEY_ENABLE_F_L2N, def.enableFL2n());
        ENABLE_F_F2H = b.comment(JechConfigSchema.COMMENT_F_F2H)
                .define(JechConfigSchema.KEY_ENABLE_F_F2H, def.enableFF2h());
        ENABLE_F_R2L = b.comment(JechConfigSchema.COMMENT_F_R2L)
                .define(JechConfigSchema.KEY_ENABLE_F_R2L, def.enableFR2l());
        ENABLE_F_K2G = b.comment(JechConfigSchema.COMMENT_F_K2G)
                .define(JechConfigSchema.KEY_ENABLE_F_K2G, def.enableFK2g());
        ENABLE_F_IANG2IAN = b.comment(JechConfigSchema.COMMENT_F_IANG2IAN)
                .define(JechConfigSchema.KEY_ENABLE_F_IANG2IAN, def.enableFIang2ian());
        ENABLE_F_UANG2UAN = b.comment(JechConfigSchema.COMMENT_F_UANG2UAN)
                .define(JechConfigSchema.KEY_ENABLE_F_UANG2UAN, def.enableFUang2uan());
        POLYPHONE_MODE = b.comment(JechConfigSchema.COMMENT_POLYPHONE_MODE)
                .defineEnum(JechConfigSchema.KEY_POLYPHONE_MODE, def.polyphoneMode());
        b.pop();

        b.push(JechConfigSchema.TOML_CAT_SHUANGPIN);
        USE_CUSTOM_SHUANGPIN = b.comment(JechConfigSchema.COMMENT_USE_CUSTOM_SHUANGPIN)
                .define(JechConfigSchema.KEY_USE_CUSTOM_SHUANGPIN, def.useCustomShuangpin());
        ACTIVE_CUSTOM_SHUANGPIN_ID = b.comment(JechConfigSchema.COMMENT_ACTIVE_CUSTOM_SHUANGPIN_ID)
                .define(JechConfigSchema.KEY_ACTIVE_CUSTOM_SHUANGPIN_ID, def.activeCustomShuangpinId());
        b.pop();

        b.push(JechConfigSchema.TOML_CAT_UI);
        UI_THEME_ID = b.comment(JechConfigSchema.COMMENT_UI_THEME_ID)
                .define(JechConfigSchema.KEY_UI_THEME_ID, def.uiThemeId());
        UI_REDUCED_MOTION = b.comment(JechConfigSchema.COMMENT_UI_REDUCED_MOTION)
                .define(JechConfigSchema.KEY_UI_REDUCED_MOTION, def.uiReducedMotion());
        UI_SOUND_ENABLED = b.comment(JechConfigSchema.COMMENT_UI_SOUND_ENABLED)
                .define(JechConfigSchema.KEY_UI_SOUND_ENABLED, def.uiSoundEnabled());
        b.pop();

        b.push(JechConfigSchema.TOML_CAT_UTILITIES);
        ENABLE_VERBOSE = b.comment(JechConfigSchema.COMMENT_ENABLE_VERBOSE)
                .define(JechConfigSchema.KEY_ENABLE_VERBOSE, def.enableVerbose());
        b.pop();

        SPEC = b.build();
    }

    private final AtomicBoolean registered = new AtomicBoolean(false);
    private volatile boolean loaded = false;
    private volatile Runnable reloadCallback;
    private volatile long lastLoadedMs = 0L;
    private volatile long lastSavedMs = 0L;

    public static void bindPlatform(IEventBus modBus, ModContainer modContainer) {
        boundModBus = modBus;
        boundModContainer = modContainer;
        NeoForgeConfigBackend instance = activeInstance;
        if (instance != null) {
            instance.tryRegister();
        }
    }

    @Override
    public String id() {
        return "neoforge-modconfigspec";
    }

    @Override
    public Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public Path primaryConfigFile() {
        return configDir().resolve("jecharacters-client.toml");
    }

    @Override
    public boolean isReady() {
        return loaded && SPEC.isLoaded();
    }

    @Override
    public void initialize(Runnable externalReloadCallback) {
        this.reloadCallback = externalReloadCallback;
        activeInstance = this;
        tryRegister();
    }

    private void tryRegister() {
        IEventBus bus = boundModBus;
        ModContainer container = boundModContainer;
        if (bus == null || container == null) {
            return;
        }
        if (!registered.compareAndSet(false, true)) {
            return;
        }
        container.registerConfig(ModConfig.Type.CLIENT, SPEC);
        bus.addListener(ModConfigEvent.Loading.class, event -> {
            if (event.getConfig().getSpec() == SPEC) {
                loaded = true;
                lastLoadedMs = System.currentTimeMillis();
                Runnable cb = reloadCallback;
                if (cb != null) {
                    cb.run();
                }
            }
        });
        bus.addListener(ModConfigEvent.Reloading.class, event -> {
            if (event.getConfig().getSpec() == SPEC) {
                loaded = true;
                lastLoadedMs = System.currentTimeMillis();
                Runnable cb = reloadCallback;
                if (cb != null) {
                    cb.run();
                }
            }
        });
    }

    @Override
    public JechConfigData read() {
        if (!isReady()) {
            return JechConfigData.defaults();
        }
        try {
            return JechConfigData.builder()
                    .keyboard(ENUM_KEYBOARD.get())
                    .enableFZh2z(ENABLE_F_ZH2Z.get())
                    .enableFSh2s(ENABLE_F_SH2S.get())
                    .enableFCh2c(ENABLE_F_CH2C.get())
                    .enableFAng2an(ENABLE_F_ANG2AN.get())
                    .enableFIng2in(ENABLE_F_ING2IN.get())
                    .enableFEng2en(ENABLE_F_ENG2EN.get())
                    .enableFU2v(ENABLE_F_U2V.get())
                    .enableChat(ENABLE_CHAT.get())
                    .enableQuote(ENABLE_QUOTE.get())
                    .enableFL2n(ENABLE_F_L2N.get())
                    .enableFF2h(ENABLE_F_F2H.get())
                    .enableFR2l(ENABLE_F_R2L.get())
                    .enableFK2g(ENABLE_F_K2G.get())
                    .enableFIang2ian(ENABLE_F_IANG2IAN.get())
                    .enableFUang2uan(ENABLE_F_UANG2UAN.get())
                    .polyphoneMode(POLYPHONE_MODE.get())
                    .useCustomShuangpin(USE_CUSTOM_SHUANGPIN.get())
                    .activeCustomShuangpinId(ACTIVE_CUSTOM_SHUANGPIN_ID.get())
                    .uiThemeId(UI_THEME_ID.get())
                    .uiReducedMotion(UI_REDUCED_MOTION.get())
                    .uiSoundEnabled(UI_SOUND_ENABLED.get())
                    .enableVerbose(ENABLE_VERBOSE.get())
                    .build();
        } catch (Exception e) {
            ConfigLogger.Holder.get().error("Failed to read NeoForge ModConfigSpec; returning defaults", e);
            return JechConfigData.defaults();
        }
    }

    @Override
    public boolean write(JechConfigData d) {
        if (!isReady() || d == null) {
            return false;
        }
        try {
            boolean dirty = false;
            dirty |= setIfChanged(ENUM_KEYBOARD, d.keyboard());
            dirty |= setIfChanged(ENABLE_F_ZH2Z, d.enableFZh2z());
            dirty |= setIfChanged(ENABLE_F_SH2S, d.enableFSh2s());
            dirty |= setIfChanged(ENABLE_F_CH2C, d.enableFCh2c());
            dirty |= setIfChanged(ENABLE_F_ANG2AN, d.enableFAng2an());
            dirty |= setIfChanged(ENABLE_F_ING2IN, d.enableFIng2in());
            dirty |= setIfChanged(ENABLE_F_ENG2EN, d.enableFEng2en());
            dirty |= setIfChanged(ENABLE_F_U2V, d.enableFU2v());
            dirty |= setIfChanged(ENABLE_CHAT, d.enableChat());
            dirty |= setIfChanged(ENABLE_QUOTE, d.enableQuote());

            dirty |= setIfChanged(ENABLE_F_L2N, d.enableFL2n());
            dirty |= setIfChanged(ENABLE_F_F2H, d.enableFF2h());
            dirty |= setIfChanged(ENABLE_F_R2L, d.enableFR2l());
            dirty |= setIfChanged(ENABLE_F_K2G, d.enableFK2g());
            dirty |= setIfChanged(ENABLE_F_IANG2IAN, d.enableFIang2ian());
            dirty |= setIfChanged(ENABLE_F_UANG2UAN, d.enableFUang2uan());
            dirty |= setIfChanged(POLYPHONE_MODE, d.polyphoneMode());

            dirty |= setIfChanged(USE_CUSTOM_SHUANGPIN, d.useCustomShuangpin());
            dirty |= setIfChanged(ACTIVE_CUSTOM_SHUANGPIN_ID, d.activeCustomShuangpinId());

            dirty |= setIfChanged(UI_THEME_ID, d.uiThemeId());
            dirty |= setIfChanged(UI_REDUCED_MOTION, d.uiReducedMotion());
            dirty |= setIfChanged(UI_SOUND_ENABLED, d.uiSoundEnabled());

            dirty |= setIfChanged(ENABLE_VERBOSE, d.enableVerbose());

            if (dirty) {
                SPEC.save();
                lastSavedMs = System.currentTimeMillis();
            }
            return true;
        } catch (Exception e) {
            ConfigLogger.Holder.get().error("Failed to write NeoForge ModConfigSpec", e);
            return false;
        }
    }

    @Override
    public void reload() {
        if (isReady() && reloadCallback != null) {
            reloadCallback.run();
        }
    }

    @Override
    public ConfigDiagnostics diagnostics() {
        return ConfigDiagnostics.builder(id())
                .configFile(primaryConfigFile())
                .loaded(isReady())
                .lastLoadedEpochMs(lastLoadedMs)
                .lastSavedEpochMs(lastSavedMs)
                .build();
    }

    private static <T> boolean setIfChanged(ConfigValue<T> entry, T newValue) {
        if (!Objects.equals(entry.get(), newValue)) {
            entry.set(newValue);
            return true;
        }
        return false;
    }
}
