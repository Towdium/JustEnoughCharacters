package me.towdium.jecharacters.utils;

import dev.vfyjxf.phonin.PhonInEngine;
import me.towdium.jecharacters.CustomShuangpinKeyboard;
import me.towdium.jecharacters.ui.model.DictEntry;
import me.towdium.jecharacters.ui.model.JechConfigSnapshot;
import me.towdium.jecharacters.ui.model.PhraseEntry;
import me.towdium.jecharacters.ui.model.ShuangpinScheme;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CustomShuangpinAndDictTest {

    @Test
    void customShuangpinAndPhrasePolyphoneMatchCorrectly() {
        ShuangpinScheme custom = ShuangpinScheme.findBuiltin("flypy")
                .copyAsCustom("custom-mv", "MultiVersion Custom")
                .withInitialKey("sh", 'q')
                .withFinalKey("an", 'm');
        CustomShuangpinKeyboard kb = new CustomShuangpinKeyboard(custom);
        assertEquals("qm", kb.encode("shan"));

        JechConfigSnapshot draft = new JechConfigSnapshot();
        draft.keyboardMode = JechConfigSnapshot.KeyboardMode.SHUANGPIN;
        draft.activeShuangpinId = "custom-mv";
        draft.customShuangpinSchemes.add(custom);
        draft.polyphoneMode = JechConfigSnapshot.PolyphoneModeOption.PRECISE;
        draft.charEntries.add(new DictEntry("鿏", Collections.singletonList("mai4"), false));
        draft.phraseEntries.add(new PhraseEntry("重铸", Arrays.asList("chong2", "zhu4"), false));

        PhonInEngine engine = Match.createPreviewEngine(draft);
        assertTrue(engine.contains("安山岩", "qm"));
        assertTrue(engine.contains("重铸台", "isvu"));
        assertFalse(engine.contains("重铸台", "vsvu"));
    }
}
