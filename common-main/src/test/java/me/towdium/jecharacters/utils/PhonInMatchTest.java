package me.towdium.jecharacters.utils;

import dev.vfyjxf.phonin.search.TreeSearcher;
import me.towdium.jecharacters.JechConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhonInMatchTest {

    @AfterEach
    void restoreDefaults() {
        JechConfig.enumKeyboard = JechConfig.Spell.QUANPIN;
        JechConfig.enableFZh2z = true;
        JechConfig.enableFSh2s = true;
        JechConfig.enableFCh2c = true;
        JechConfig.enableFAng2an = true;
        JechConfig.enableFIng2in = true;
        JechConfig.enableFEng2en = true;
        JechConfig.enableFU2v = true;
        Match.onConfigChange();
    }

    @Test
    void quanpinAndInitialsMatch() {
        assertTrue(Match.contains("钻石剑", "zuanshijian"));
        assertTrue(Match.contains("钻石剑", "zsj"));
        assertTrue(Match.contains("铁锭", "td"));
        assertFalse(Match.contains("钻石剑", "mujian"));
    }

    @Test
    void overlayCharactersMatch() {
        assertTrue(Match.contains("\u9FCF", "mai"));
        assertTrue(Match.contains("\uE900", "lu"));
        assertTrue(Match.contains("𬭛", "bo"));
        assertTrue(Match.contains("𬬻", "lu"));
    }

    @Test
    void treeSearcherReturnsMatchingEntries() {
        TreeSearcher<String> tree = Match.searcher();
        tree.put("钻石剑", "diamond_sword");
        tree.put("铁锭", "iron_ingot");

        List<String> results = tree.search("zsj");
        assertEquals(1, results.size());
        assertEquals("diamond_sword", results.get(0));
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

    @Test
    void daqianZhuyinMatches() {
        JechConfig.enumKeyboard = JechConfig.Spell.DAQIAN;
        Match.onConfigChange();

        assertTrue(Match.contains("安山岩", "0"));
        assertTrue(Match.contains("鐵錠", "w"));
    }

    @Test
    void containsDefaultHonorsKotlinDefaultMask() {
        assertTrue(Match.containsDefault("钻石剑", "ZSJ", true, 0, null));
        assertTrue(Match.containsDefault("钻石剑", "zsj", false, 2, null));
        assertFalse(Match.containsDefault("钻石剑", "mujian", true, 2, null));
    }
}
