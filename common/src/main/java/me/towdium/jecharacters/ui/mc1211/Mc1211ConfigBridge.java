package me.towdium.jecharacters.ui.mc1211;

import com.google.gson.GsonBuilder;
import dev.vfyjxf.phonin.PhonInEngine;
import me.towdium.jecharacters.config.JechConfig;
import me.towdium.jecharacters.config.JechConfigAction;
import me.towdium.jecharacters.config.JechExtensionStorage;
import me.towdium.jecharacters.ui.model.DictEntry;
import me.towdium.jecharacters.ui.model.JechConfigSnapshot;
import me.towdium.jecharacters.ui.model.PhraseEntry;
import me.towdium.jecharacters.ui.model.ShuangpinScheme;
import me.towdium.jecharacters.ui.spi.JechConfigBridge;
import me.towdium.jecharacters.utils.Match;
import me.towdium.jecharacters.utils.Profiler;
import net.minecraft.client.Minecraft;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Minecraft 1.21.1 PhonIn domain SPI implementation of {@link JechConfigBridge}.
 */
public final class Mc1211ConfigBridge implements JechConfigBridge {

    private static final Pattern VALID_READING = Pattern.compile("^[a-zvü]+[1-5]?$");

    private int cachedDraftHash = 0;
    private PhonInEngine cachedPreviewEngine = null;

    @Override
    public Capabilities capabilities() {
        return Capabilities.fullPhonin();
    }

    @Override
    public JechConfigSnapshot loadSnapshot() {
        JechConfigSnapshot s = new JechConfigSnapshot();
        if (JechConfig.useCustomShuangpin && JechConfig.findActiveCustomScheme() != null) {
            s.keyboardMode = JechConfigSnapshot.KeyboardMode.SHUANGPIN;
            s.activeShuangpinId = JechConfig.activeCustomShuangpinId;
        } else if (JechConfig.enumKeyboard == JechConfig.Spell.QUANPIN) {
            s.keyboardMode = JechConfigSnapshot.KeyboardMode.QUANPIN;
            s.activeShuangpinId = "flypy";
        } else if (JechConfig.enumKeyboard == JechConfig.Spell.DAQIAN) {
            s.keyboardMode = JechConfigSnapshot.KeyboardMode.DAQIAN;
            s.activeShuangpinId = "flypy";
        } else {
            s.keyboardMode = JechConfigSnapshot.KeyboardMode.SHUANGPIN;
            s.activeShuangpinId = spellToShuangpinId(JechConfig.enumKeyboard);
        }

        s.customShuangpinSchemes.addAll(JechConfig.customShuangpinSchemes);

        s.fuzzyZh2z = JechConfig.enableFZh2z;
        s.fuzzySh2s = JechConfig.enableFSh2s;
        s.fuzzyCh2c = JechConfig.enableFCh2c;
        s.fuzzyAng2an = JechConfig.enableFAng2an;
        s.fuzzyIng2in = JechConfig.enableFIng2in;
        s.fuzzyEng2en = JechConfig.enableFEng2en;
        s.fuzzyU2v = JechConfig.enableFU2v;

        s.fuzzyL2n = JechConfig.enableFL2n;
        s.fuzzyF2h = JechConfig.enableFF2h;
        s.fuzzyR2l = JechConfig.enableFR2l;
        s.fuzzyK2g = JechConfig.enableFK2g;
        s.fuzzyIang2ian = JechConfig.enableFIang2ian;
        s.fuzzyUang2uan = JechConfig.enableFUang2uan;
        s.polyphoneMode = JechConfig.polyphoneMode;

        s.enableQuote = JechConfig.enableQuote;
        s.enableChat = JechConfig.enableChat;
        s.enableVerbose = JechConfig.enableVerbose;

        s.themeId = JechConfig.uiThemeId;
        s.reducedMotion = JechConfig.uiReducedMotion;
        s.uiSoundEnabled = JechConfig.uiSoundEnabled;

        // Merge user char entries + built-in chemical element overlay entries (user overrides built-in display)
        Map<String, DictEntry> mergedChars = new LinkedHashMap<>();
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

    @Override
    public void applyAndSave(JechConfigSnapshot s) {
        JechConfig.customShuangpinSchemes.clear();
        JechConfig.customShuangpinSchemes.addAll(s.customShuangpinSchemes);

        if (s.keyboardMode == JechConfigSnapshot.KeyboardMode.QUANPIN) {
            JechConfig.useCustomShuangpin = false;
            JechConfig.enumKeyboard = JechConfig.Spell.QUANPIN;
        } else if (s.keyboardMode == JechConfigSnapshot.KeyboardMode.DAQIAN) {
            JechConfig.useCustomShuangpin = false;
            JechConfig.enumKeyboard = JechConfig.Spell.DAQIAN;
        } else {
            ShuangpinScheme active = s.resolveActiveShuangpin();
            if (active.builtin()) {
                JechConfig.useCustomShuangpin = false;
                JechConfig.enumKeyboard = shuangpinIdToSpell(active.id());
            } else {
                JechConfig.useCustomShuangpin = true;
                JechConfig.activeCustomShuangpinId = active.id();
                JechConfig.enumKeyboard = JechConfig.Spell.XIAOHE;
            }
        }

        JechConfig.enableFZh2z = s.fuzzyZh2z;
        JechConfig.enableFSh2s = s.fuzzySh2s;
        JechConfig.enableFCh2c = s.fuzzyCh2c;
        JechConfig.enableFAng2an = s.fuzzyAng2an;
        JechConfig.enableFIng2in = s.fuzzyIng2in;
        JechConfig.enableFEng2en = s.fuzzyEng2en;
        JechConfig.enableFU2v = s.fuzzyU2v;

        JechConfig.enableFL2n = s.fuzzyL2n;
        JechConfig.enableFF2h = s.fuzzyF2h;
        JechConfig.enableFR2l = s.fuzzyR2l;
        JechConfig.enableFK2g = s.fuzzyK2g;
        JechConfig.enableFIang2ian = s.fuzzyIang2ian;
        JechConfig.enableFUang2uan = s.fuzzyUang2uan;
        JechConfig.polyphoneMode = s.polyphoneMode;

        JechConfig.enableQuote = s.enableQuote;
        JechConfig.enableChat = s.enableChat;
        JechConfig.enableVerbose = s.enableVerbose;

        JechConfig.uiThemeId = s.themeId;
        JechConfig.uiReducedMotion = s.reducedMotion;
        JechConfig.uiSoundEnabled = s.uiSoundEnabled;

        JechConfig.userCharEntries.clear();
        for (DictEntry entry : s.charEntries) {
            if (!entry.builtin()) {
                JechConfig.userCharEntries.add(entry);
            }
        }

        JechConfig.userPhraseEntries.clear();
        for (PhraseEntry entry : s.phraseEntries) {
            if (!entry.builtin()) {
                JechConfig.userPhraseEntries.add(entry);
            }
        }

        JechExtensionStorage.saveAllFromConfig();
        ServiceLoader.load(JechConfigAction.class, JechConfigAction.class.getClassLoader())
                .findFirst()
                .ifPresent(JechConfigAction::saveCoreConfig);
        Match.onConfigChange();
        cachedPreviewEngine = null;
    }

    @Override
    public JechConfigSnapshot defaultSnapshot() {
        JechConfigSnapshot def = new JechConfigSnapshot();
        def.charEntries.addAll(Match.builtinOverlayEntries());
        return def;
    }

    @Override
    public boolean testMatch(JechConfigSnapshot draft, String candidateText, String query) {
        if (query == null || query.isEmpty()) {
            return false;
        }
        return previewEngine(draft).contains(candidateText, query);
    }

    @Override
    public String encodePreview(JechConfigSnapshot draft, String candidateText) {
        return Match.encodePreview(previewEngine(draft), candidateText);
    }

    @Override
    public boolean isValidReading(String reading) {
        if (reading == null) {
            return false;
        }
        String norm = reading.trim().toLowerCase(Locale.ROOT);
        return VALID_READING.matcher(norm).matches();
    }

    @Override
    public void runProfilerAsync(Consumer<ProfilerResult> onComplete) {
        Thread t = new Thread(() -> {
            ProfilerResult result;
            try {
                Profiler.Report report = Profiler.getInstance().run();
                String json = new GsonBuilder().setPrettyPrinting().create().toJson(report);
                try (OutputStreamWriter osw = new OutputStreamWriter(new FileOutputStream("logs/jecharacters.txt"), StandardCharsets.UTF_8)) {
                    osw.write(json);
                    osw.flush();
                }
                result = new ProfilerResult(true, "分析完成！已导出至 logs/jecharacters.txt，可在下方预览或上传", json);
            } catch (IOException | RuntimeException e) {
                result = new ProfilerResult(false, "导出分析报告失败: " + e.getMessage());
            }
            ProfilerResult finalRes = result;
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) {
                mc.execute(() -> onComplete.accept(finalRes));
            } else {
                onComplete.accept(finalRes);
            }
        }, "JECH-Profiler");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private PhonInEngine previewEngine(JechConfigSnapshot draft) {
        int hash = draft.hashCode();
        if (cachedPreviewEngine == null || cachedDraftHash != hash) {
            cachedPreviewEngine = Match.createPreviewEngine(draft);
            cachedDraftHash = hash;
        }
        return cachedPreviewEngine;
    }

    private static String spellToShuangpinId(JechConfig.Spell spell) {
        switch (spell) {
            case ZIRANMA:
                return "zrm";
            case SOUGOU:
                return "sogou";
            case GUOBIAO:
                return "guobiao";
            case MICROSOFT:
                return "mspy";
            case PINYINPP:
                return "pyjj";
            case ZIGUANG:
                return "ziguang";
            case ABC:
                return "abc";
            case XIAOHE:
            default:
                return "flypy";
        }
    }

    private static JechConfig.Spell shuangpinIdToSpell(String id) {
        switch (id.toLowerCase(Locale.ROOT)) {
            case "zrm":
                return JechConfig.Spell.ZIRANMA;
            case "sogou":
                return JechConfig.Spell.SOUGOU;
            case "guobiao":
                return JechConfig.Spell.GUOBIAO;
            case "mspy":
                return JechConfig.Spell.MICROSOFT;
            case "pyjj":
                return JechConfig.Spell.PINYINPP;
            case "ziguang":
                return JechConfig.Spell.ZIGUANG;
            case "abc":
                return JechConfig.Spell.ABC;
            case "flypy":
            default:
                return JechConfig.Spell.XIAOHE;
        }
    }
}
