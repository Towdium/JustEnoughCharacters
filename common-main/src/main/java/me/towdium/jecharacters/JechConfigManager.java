package me.towdium.jecharacters;

import me.towdium.jecharacters.config.core.ConfigDiagnostics;
import me.towdium.jecharacters.config.core.ConfigLogger;
import me.towdium.jecharacters.config.core.JechConfigData;
import me.towdium.jecharacters.config.core.KeyboardPreset;
import me.towdium.jecharacters.config.core.PolyphonePolicy;
import me.towdium.jecharacters.config.spi.InMemoryConfigBackend;
import me.towdium.jecharacters.config.spi.JechConfigCoordinator;
import me.towdium.jecharacters.config.storage.ExtensionFilesStore;
import me.towdium.jecharacters.ui.model.DictCodec;
import me.towdium.jecharacters.ui.model.DictEntry;
import me.towdium.jecharacters.ui.model.JechConfigSnapshot;
import me.towdium.jecharacters.ui.model.PhraseEntry;
import me.towdium.jecharacters.ui.model.ShuangpinScheme;
import me.towdium.jecharacters.utils.Match;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Central Java 8 middle-layer facade bridging {@link JechConfigCoordinator} (SPI backends + atomic extension storage)
 * with {@link JechConfig} static runtime fields, {@link Match}, and OreUI {@link JechConfigSnapshot}.
 */
public final class JechConfigManager {

    private static final Logger LOGGER = LogManager.getLogger("Jech Config");
    private static final Object INIT_LOCK = new Object();
    private static volatile JechConfigCoordinator coordinator;

    private JechConfigManager() {
    }

    public static JechConfigCoordinator coordinator() {
        JechConfigCoordinator c = coordinator;
        if (c == null) {
            synchronized (INIT_LOCK) {
                if (coordinator == null) {
                    installLogger();
                    JechConfigCoordinator created = new JechConfigCoordinator(JechConfigCoordinator.discoverBackend());
                    created.addListener(JechConfigManager::syncToRuntime);
                    coordinator = created;
                }
                c = coordinator;
            }
        }
        return c;
    }

    public static void initialize() {
        JechConfig.reload = JechConfigManager::reload;
        coordinator().initialize();
    }

    public static void useTestDirectory(Path dir) {
        synchronized (INIT_LOCK) {
            installLogger();
            if (coordinator != null) {
                coordinator.close();
            }
            JechConfigCoordinator created = new JechConfigCoordinator(new InMemoryConfigBackend(dir, true));
            created.addListener(JechConfigManager::syncToRuntime);
            coordinator = created;
            created.initialize();
        }
    }

    public static void reload() {
        coordinator().reloadFromDisk();
    }

    public static JechConfigData current() {
        return coordinator().current();
    }

    public static ConfigDiagnostics diagnostics() {
        return coordinator().diagnostics();
    }

    public static Path configDir() {
        return coordinator().configDir();
    }

    public static void setKeyboard(JechConfig.Spell spell) {
        KeyboardPreset preset = spellToPreset(spell);
        coordinator().updateCore(b -> b.keyboard(preset).useCustomShuangpin(false));
    }

    public static void setKeyboardAndDisableQuote(JechConfig.Spell spell) {
        KeyboardPreset preset = spellToPreset(spell);
        coordinator().updateCore(b -> b.keyboard(preset).useCustomShuangpin(false).enableQuote(false));
    }

    public static void setEnableVerbose(boolean verbose) {
        coordinator().updateCore(b -> b.enableVerbose(verbose));
    }

    public static void setEnableQuote(boolean quote) {
        coordinator().updateCore(b -> b.enableQuote(quote));
    }

    public static void saveFromStaticFields() {
        JechConfigData core = readFromStaticFields();
        List<String> schemeJsons = new ArrayList<String>();
        List<String> schemeIds = new ArrayList<String>();
        for (ShuangpinScheme scheme : JechConfig.customShuangpinSchemes) {
            schemeJsons.add(scheme.toJson());
            schemeIds.add(scheme.id());
        }
        List<DictEntry> userChars = filterUserChars(JechConfig.userCharEntries);
        List<PhraseEntry> userPhrases = filterUserPhrases(JechConfig.userPhraseEntries);
        coordinator().commitAll(
                core,
                schemeJsons,
                schemeIds,
                DictCodec.serializeCharTsv(userChars),
                !userChars.isEmpty(),
                DictCodec.serializePhraseTsv(userPhrases),
                !userPhrases.isEmpty()
        );
    }

    public static JechConfigSnapshot toSnapshot() {
        JechConfigData d = current();
        JechConfigSnapshot s = new JechConfigSnapshot();

        if (d.useCustomShuangpin() && JechConfig.findActiveCustomScheme() != null) {
            s.keyboardMode = JechConfigSnapshot.KeyboardMode.SHUANGPIN;
            s.activeShuangpinId = d.activeCustomShuangpinId();
        } else if (d.keyboard() == KeyboardPreset.QUANPIN) {
            s.keyboardMode = JechConfigSnapshot.KeyboardMode.QUANPIN;
            s.activeShuangpinId = "flypy";
        } else if (d.keyboard() == KeyboardPreset.DAQIAN) {
            s.keyboardMode = JechConfigSnapshot.KeyboardMode.DAQIAN;
            s.activeShuangpinId = "flypy";
        } else {
            s.keyboardMode = JechConfigSnapshot.KeyboardMode.SHUANGPIN;
            s.activeShuangpinId = d.keyboard().shortId();
        }

        s.customShuangpinSchemes.addAll(JechConfig.customShuangpinSchemes);

        s.fuzzyZh2z = d.enableFZh2z();
        s.fuzzySh2s = d.enableFSh2s();
        s.fuzzyCh2c = d.enableFCh2c();
        s.fuzzyAng2an = d.enableFAng2an();
        s.fuzzyIng2in = d.enableFIng2in();
        s.fuzzyEng2en = d.enableFEng2en();
        s.fuzzyU2v = d.enableFU2v();

        s.fuzzyL2n = d.enableFL2n();
        s.fuzzyF2h = d.enableFF2h();
        s.fuzzyR2l = d.enableFR2l();
        s.fuzzyK2g = d.enableFK2g();
        s.fuzzyIang2ian = d.enableFIang2ian();
        s.fuzzyUang2uan = d.enableFUang2uan();
        s.polyphoneMode = policyToUi(d.polyphoneMode());

        s.enableQuote = d.enableQuote();
        s.enableChat = d.enableChat();
        s.enableVerbose = d.enableVerbose();

        s.themeId = d.uiThemeId();
        s.reducedMotion = d.uiReducedMotion();
        s.uiSoundEnabled = d.uiSoundEnabled();

        Map<String, DictEntry> mergedChars = new LinkedHashMap<String, DictEntry>();
        for (DictEntry user : JechConfig.userCharEntries) {
            mergedChars.put(user.character(), user);
        }
        for (DictEntry builtin : Match.builtinOverlayEntries()) {
            mergedChars.putIfAbsent(builtin.character(), builtin);
        }
        s.charEntries.addAll(mergedChars.values());
        s.phraseEntries.addAll(JechConfig.userPhraseEntries);
        return s;
    }

    public static void applySnapshot(JechConfigSnapshot s) {
        JechConfigData.Builder b = JechConfigData.builder();

        if (s.keyboardMode == JechConfigSnapshot.KeyboardMode.QUANPIN) {
            b.useCustomShuangpin(false).keyboard(KeyboardPreset.QUANPIN);
        } else if (s.keyboardMode == JechConfigSnapshot.KeyboardMode.DAQIAN) {
            b.useCustomShuangpin(false).keyboard(KeyboardPreset.DAQIAN);
        } else {
            ShuangpinScheme active = s.resolveActiveShuangpin();
            if (active.builtin()) {
                b.useCustomShuangpin(false).keyboard(KeyboardPreset.parse(active.id(), KeyboardPreset.XIAOHE));
            } else {
                b.useCustomShuangpin(true)
                        .activeCustomShuangpinId(active.id())
                        .keyboard(KeyboardPreset.XIAOHE);
            }
        }

        b.enableFZh2z(s.fuzzyZh2z)
                .enableFSh2s(s.fuzzySh2s)
                .enableFCh2c(s.fuzzyCh2c)
                .enableFAng2an(s.fuzzyAng2an)
                .enableFIng2in(s.fuzzyIng2in)
                .enableFEng2en(s.fuzzyEng2en)
                .enableFU2v(s.fuzzyU2v)
                .enableFL2n(s.fuzzyL2n)
                .enableFF2h(s.fuzzyF2h)
                .enableFR2l(s.fuzzyR2l)
                .enableFK2g(s.fuzzyK2g)
                .enableFIang2ian(s.fuzzyIang2ian)
                .enableFUang2uan(s.fuzzyUang2uan)
                .polyphoneMode(uiToPolicy(s.polyphoneMode))
                .enableQuote(s.enableQuote)
                .enableChat(s.enableChat)
                .enableVerbose(s.enableVerbose)
                .uiThemeId(s.themeId)
                .uiReducedMotion(s.reducedMotion)
                .uiSoundEnabled(s.uiSoundEnabled);

        List<String> schemeJsons = new ArrayList<String>();
        List<String> schemeIds = new ArrayList<String>();
        for (ShuangpinScheme scheme : s.customShuangpinSchemes) {
            schemeJsons.add(scheme.toJson());
            schemeIds.add(scheme.id());
        }
        List<DictEntry> userChars = filterUserChars(s.charEntries);
        List<PhraseEntry> userPhrases = filterUserPhrases(s.phraseEntries);

        coordinator().commitAll(
                b.build(),
                schemeJsons,
                schemeIds,
                DictCodec.serializeCharTsv(userChars),
                !userChars.isEmpty(),
                DictCodec.serializePhraseTsv(userPhrases),
                !userPhrases.isEmpty()
        );
    }

    private static void syncToRuntime(JechConfigData d, ExtensionFilesStore.LoadedExtensions ext) {
        JechConfig.customShuangpinSchemes.clear();
        if (ext != null && ext.customSchemeJsons() != null) {
            for (String rawJson : ext.customSchemeJsons()) {
                try {
                    JechConfig.customShuangpinSchemes.add(ShuangpinScheme.fromJson(rawJson));
                } catch (Exception e) {
                    LOGGER.warn("Skipping invalid custom Shuangpin scheme entry", e);
                }
            }
        }

        JechConfig.userCharEntries.clear();
        if (ext != null && ext.charDictTsv() != null && !ext.charDictTsv().isEmpty()) {
            JechConfig.userCharEntries.addAll(DictCodec.parseCharTsv(ext.charDictTsv()));
        }

        JechConfig.userPhraseEntries.clear();
        if (ext != null && ext.phraseDictTsv() != null && !ext.phraseDictTsv().isEmpty()) {
            JechConfig.userPhraseEntries.addAll(DictCodec.parsePhraseTsv(ext.phraseDictTsv()));
        }

        JechConfig.enumKeyboard = presetToSpell(d.keyboard());
        JechConfig.enableQuote = d.enableQuote();
        JechConfig.enableChat = d.enableChat();

        JechConfig.enableFZh2z = d.enableFZh2z();
        JechConfig.enableFSh2s = d.enableFSh2s();
        JechConfig.enableFCh2c = d.enableFCh2c();
        JechConfig.enableFAng2an = d.enableFAng2an();
        JechConfig.enableFIng2in = d.enableFIng2in();
        JechConfig.enableFEng2en = d.enableFEng2en();
        JechConfig.enableFU2v = d.enableFU2v();

        JechConfig.enableFL2n = d.enableFL2n();
        JechConfig.enableFF2h = d.enableFF2h();
        JechConfig.enableFR2l = d.enableFR2l();
        JechConfig.enableFK2g = d.enableFK2g();
        JechConfig.enableFIang2ian = d.enableFIang2ian();
        JechConfig.enableFUang2uan = d.enableFUang2uan();
        JechConfig.polyphoneMode = policyToUi(d.polyphoneMode());

        JechConfig.useCustomShuangpin = d.useCustomShuangpin() && JechConfig.findActiveCustomScheme() != null;
        JechConfig.activeCustomShuangpinId = d.activeCustomShuangpinId();

        JechConfig.uiThemeId = d.uiThemeId();
        JechConfig.uiReducedMotion = d.uiReducedMotion();
        JechConfig.uiSoundEnabled = d.uiSoundEnabled();

        JechConfig.enableVerbose = d.enableVerbose();

        Match.onConfigChange();
    }

    private static JechConfigData readFromStaticFields() {
        return JechConfigData.builder()
                .keyboard(spellToPreset(JechConfig.enumKeyboard))
                .enableQuote(JechConfig.enableQuote)
                .enableChat(JechConfig.enableChat)
                .enableFZh2z(JechConfig.enableFZh2z)
                .enableFSh2s(JechConfig.enableFSh2s)
                .enableFCh2c(JechConfig.enableFCh2c)
                .enableFAng2an(JechConfig.enableFAng2an)
                .enableFIng2in(JechConfig.enableFIng2in)
                .enableFEng2en(JechConfig.enableFEng2en)
                .enableFU2v(JechConfig.enableFU2v)
                .enableFL2n(JechConfig.enableFL2n)
                .enableFF2h(JechConfig.enableFF2h)
                .enableFR2l(JechConfig.enableFR2l)
                .enableFK2g(JechConfig.enableFK2g)
                .enableFIang2ian(JechConfig.enableFIang2ian)
                .enableFUang2uan(JechConfig.enableFUang2uan)
                .polyphoneMode(uiToPolicy(JechConfig.polyphoneMode))
                .useCustomShuangpin(JechConfig.useCustomShuangpin)
                .activeCustomShuangpinId(JechConfig.activeCustomShuangpinId)
                .uiThemeId(JechConfig.uiThemeId)
                .uiReducedMotion(JechConfig.uiReducedMotion)
                .uiSoundEnabled(JechConfig.uiSoundEnabled)
                .enableVerbose(JechConfig.enableVerbose)
                .build();
    }

    private static List<DictEntry> filterUserChars(List<DictEntry> all) {
        List<DictEntry> out = new ArrayList<DictEntry>();
        for (DictEntry e : all) {
            if (!e.builtin()) {
                out.add(e);
            }
        }
        return out;
    }

    private static List<PhraseEntry> filterUserPhrases(List<PhraseEntry> all) {
        List<PhraseEntry> out = new ArrayList<PhraseEntry>();
        for (PhraseEntry e : all) {
            if (!e.builtin()) {
                out.add(e);
            }
        }
        return out;
    }

    public static KeyboardPreset spellToPreset(JechConfig.Spell spell) {
        if (spell == null) {
            return KeyboardPreset.QUANPIN;
        }
        return KeyboardPreset.parse(spell.name(), KeyboardPreset.QUANPIN);
    }

    public static JechConfig.Spell presetToSpell(KeyboardPreset preset) {
        if (preset == null) {
            return JechConfig.Spell.QUANPIN;
        }
        try {
            return JechConfig.Spell.valueOf(preset.name());
        } catch (IllegalArgumentException e) {
            return JechConfig.Spell.QUANPIN;
        }
    }

    private static JechConfigSnapshot.PolyphoneModeOption policyToUi(PolyphonePolicy policy) {
        if (policy == null) {
            return JechConfigSnapshot.PolyphoneModeOption.ANY;
        }
        try {
            return JechConfigSnapshot.PolyphoneModeOption.valueOf(policy.name());
        } catch (IllegalArgumentException e) {
            return JechConfigSnapshot.PolyphoneModeOption.ANY;
        }
    }

    private static PolyphonePolicy uiToPolicy(JechConfigSnapshot.PolyphoneModeOption option) {
        if (option == null) {
            return PolyphonePolicy.ANY;
        }
        return PolyphonePolicy.parse(option.name().toUpperCase(Locale.ROOT), PolyphonePolicy.ANY);
    }

    private static void installLogger() {
        ConfigLogger.Holder.set(new ConfigLogger() {
            @Override
            public void info(String message) {
                LOGGER.info(message);
            }

            @Override
            public void warn(String message) {
                LOGGER.warn(message);
            }

            @Override
            public void warn(String message, Throwable error) {
                LOGGER.warn(message, error);
            }

            @Override
            public void error(String message, Throwable error) {
                LOGGER.error(message, error);
            }
        });
    }
}
