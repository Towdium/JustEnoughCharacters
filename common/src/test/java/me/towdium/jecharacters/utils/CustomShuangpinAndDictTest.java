package me.towdium.jecharacters.utils;

import dev.vfyjxf.phonin.PhonInEngine;
import me.towdium.jecharacters.config.JechConfig;
import me.towdium.jecharacters.config.JechExtensionStorage;
import me.towdium.jecharacters.ui.model.DictEntry;
import me.towdium.jecharacters.ui.model.JechConfigSnapshot;
import me.towdium.jecharacters.ui.model.PhraseEntry;
import me.towdium.jecharacters.ui.model.ShuangpinScheme;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CustomShuangpinAndDictTest {

    @AfterEach
    void restoreDefaults() {
        JechConfig.enumKeyboard = JechConfig.Spell.QUANPIN;
        JechConfig.useCustomShuangpin = false;
        JechConfig.activeCustomShuangpinId = "";
        JechConfig.customShuangpinSchemes.clear();
        JechConfig.userCharEntries.clear();
        JechConfig.userPhraseEntries.clear();
        JechConfig.polyphoneMode = JechConfigSnapshot.PolyphoneModeOption.ANY;
        Match.onConfigChange();
    }

    @Test
    void customShuangpinSchemeMatchesThroughPhonin() {
        ShuangpinScheme custom = ShuangpinScheme.findBuiltin("flypy")
                .copyAsCustom("custom_test", "测试双拼")
                .withInitialKey("sh", 'q')
                .withZeroInitial(ShuangpinScheme.ZeroInitialMode.O_PREFIX, 'o', false);

        JechConfig.customShuangpinSchemes.add(custom);
        JechConfig.useCustomShuangpin = true;
        JechConfig.activeCustomShuangpinId = "custom_test";
        Match.onConfigChange();

        // 安(oj) 山(qj) 岩(yj)
        assertTrue(Match.contains("安山岩", "ojqjyj"));
        assertTrue(Match.contains("安山岩", "ojqj"));
        assertFalse(Match.contains("安山岩", "ojujyj"));
    }

    @Test
    void customSingleCharAndMultiCharPhraseDictionaryLiveReload() {
        // 1. Custom single-char reading override
        JechConfig.userCharEntries.add(new DictEntry("\uE999", Collections.singletonList("kuang4"), false));
        // 2. Multi-character polyphone phrase ("重制" -> chong2 zhi4)
        JechConfig.userPhraseEntries.add(new PhraseEntry("重制", Arrays.asList("chong2", "zhi4"), false));
        JechConfig.polyphoneMode = JechConfigSnapshot.PolyphoneModeOption.PRECISE;
        Match.onConfigChange();

        assertTrue(Match.contains("定制\uE999石", "kuang"));
        assertTrue(Match.contains("重制版", "chongzhi"));
        assertFalse(Match.contains("重制版", "zhongzhi"),
                "In PRECISE polyphone mode, 重制 should match chongzhi rather than zhongzhi");
    }

    @Test
    void previewEngineAndExtensionStorageRoundTrip(@TempDir Path tempDir) {
        JechExtensionStorage.setConfigDir(tempDir);
        ShuangpinScheme custom = ShuangpinScheme.findBuiltin("zrm")
                .copyAsCustom("my_zrm", "个人自然码")
                .withInitialKey("zh", 'a');

        JechConfig.customShuangpinSchemes.add(custom);
        JechConfig.useCustomShuangpin = true;
        JechConfig.activeCustomShuangpinId = "my_zrm";
        JechConfig.userCharEntries.add(new DictEntry("\uE998", Collections.singletonList("ding4"), false));
        JechConfig.userPhraseEntries.add(new PhraseEntry("重庆", Arrays.asList("chong2", "qing4"), false));
        JechConfig.uiThemeId = "ore-light";
        JechExtensionStorage.saveAllFromConfig();

        JechConfig.customShuangpinSchemes.clear();
        JechConfig.userCharEntries.clear();
        JechConfig.userPhraseEntries.clear();
        JechConfig.useCustomShuangpin = false;
        JechConfig.uiThemeId = "ore-dark";

        JechExtensionStorage.loadAllIntoConfig();
        assertTrue(JechConfig.useCustomShuangpin);
        assertEquals("my_zrm", JechConfig.activeCustomShuangpinId);
        assertEquals("ore-light", JechConfig.uiThemeId);
        assertEquals(1, JechConfig.customShuangpinSchemes.size());
        assertEquals(1, JechConfig.userCharEntries.size());
        assertEquals(1, JechConfig.userPhraseEntries.size());

        JechConfigSnapshot draft = new JechConfigSnapshot();
        draft.keyboardMode = JechConfigSnapshot.KeyboardMode.SHUANGPIN;
        draft.customShuangpinSchemes.add(custom);
        draft.activeShuangpinId = "my_zrm";
        draft.phraseEntries.add(new PhraseEntry("重庆", Arrays.asList("chong2", "qing4"), false));
        draft.polyphoneMode = JechConfigSnapshot.PolyphoneModeOption.PRECISE;

        PhonInEngine preview = Match.createPreviewEngine(draft);
        assertTrue(preview.contains("重庆", "isqy")); // ch=i, ong=s -> is; q=q, ing=y -> qy
        assertEquals("isqy", Match.encodePreview(preview, "重庆"));
    }
}
