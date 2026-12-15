package me.towdium.jecharacters.utils;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhonInMatchTest {

    @Test
    void testContainsAndStartsWithPinyin() {
        assertTrue(Match.contains("铁锭", "td"));
        assertTrue(Match.contains("钻石剑", "zsj"));
        assertTrue(Match.startsWith("金苹果", "jpg"));
        assertTrue(Match.startsWith("附魔金苹果", "jpg", 2));
        assertFalse(Match.startsWith("金苹果", "pg"));
        assertFalse(Match.contains((String) null, "td"));
        assertFalse(Match.contains("铁锭", null));
        assertFalse(Match.startsWith(null, "td"));
    }

    @Test
    void testEqualsAndRegexNullSafety() {
        assertTrue(Match.equals("铁锭", "td"));
        assertFalse(Match.equals(null, "td"));
        assertFalse(Match.equals("铁锭", null));
        assertFalse(Match.matches(null, "td"));
        assertFalse(Match.matches("铁锭", null));
        assertFalse(Match.matcher(null, "铁锭").matches());
        assertFalse(Match.matcher(Pattern.compile("td"), null).matches());
        assertTrue(Match.matcher(Pattern.compile(".*td.*"), "铁锭").matches());
        assertNull(Match.wrap(null));
    }

    @Test
    void testShadowLuceneFieldFilterAndLanguages() {
        assertTrue(ShadowLuceneHooks.matchesFieldFilter("page_title_zh_cn", "suffix:_cn,_zh"));
        assertTrue(ShadowLuceneHooks.matchesFieldFilter("page_text_zh", "suffix:_cn,_zh"));
        assertFalse(ShadowLuceneHooks.matchesFieldFilter("page_title_en_us", "suffix:_cn,_zh"));
        assertFalse(ShadowLuceneHooks.matchesFieldFilter(null, "suffix:_cn,_zh"));
        assertTrue(ShadowLuceneHooks.matchesFieldFilter("titleCjk", "exact:titleCjk,tagsCjk"));
        assertFalse(ShadowLuceneHooks.matchesFieldFilter("title", "exact:titleCjk,tagsCjk"));
        assertTrue(ShadowLuceneHooks.matchesFieldFilter("anything", ""));

        assertEquals(
                Arrays.asList("zh_cn", "zh_tw", "cn", "zh"),
                ShadowLuceneHooks.collectChineseLanguages(Arrays.asList("en_us", "zh_cn", "ja_jp", "zh_tw", "cn", "zh")));
        assertTrue(ShadowLuceneHooks.collectChineseLanguages(Arrays.asList("en_us", "de_de")).isEmpty());
    }
}
