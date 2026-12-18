package me.towdium.jecharacters.utils;

import me.towdium.jecharacters.config.JechConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ShuangpinZeroInitialTest {

    @AfterEach
    void restoreDefaultKeyboard() {
        JechConfig.enumKeyboard = JechConfig.Spell.QUANPIN;
        Match.onConfigChange();
    }

    @Test
    void microsoftShuangpinSupportsZeroInitials() {
        JechConfig.enumKeyboard = JechConfig.Spell.MICROSOFT;
        Match.onConfigChange();

        assertTrue(Match.contains("安山岩", "ojujyj"));
        assertTrue(Match.contains("安山岩", "ojuj"));
        assertTrue(Match.contains("安山岩", "oj"));
        assertTrue(Match.contains("恩", "of"));
        assertTrue(Match.contains("阿", "oa"));
        assertTrue(Match.contains("欧", "ob"));
        assertTrue(Match.contains("哦", "oo"));
    }

    @Test
    void ziranmaShuangpinSupportsBothOPrefixAndStandardZeroInitials() {
        JechConfig.enumKeyboard = JechConfig.Spell.ZIRANMA;
        Match.onConfigChange();

        assertTrue(Match.contains("安山岩", "ojujyj"));
        assertTrue(Match.contains("安山岩", "ajujyj"));
        assertTrue(Match.contains("安山岩", "ojuj"));
        assertTrue(Match.contains("恩", "of"));
        assertTrue(Match.contains("恩", "ef"));
        assertTrue(Match.contains("阿", "oa"));
        assertTrue(Match.contains("阿", "aa"));
        assertTrue(Match.contains("欧", "ob"));
        assertTrue(Match.contains("哦", "oo"));
    }

    @Test
    void xiaoheShuangpinSupportsStandardTwoLetterZeroInitials() {
        JechConfig.enumKeyboard = JechConfig.Spell.XIAOHE;
        Match.onConfigChange();

        assertTrue(Match.contains("安山岩", "anujyj"));
        assertTrue(Match.contains("安山岩", "ajujyj"));
        assertTrue(Match.contains("恩", "en"));
        assertTrue(Match.contains("恩", "ef"));
    }
}
