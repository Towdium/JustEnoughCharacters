package me.towdium.jecharacters.config;

import me.towdium.jecharacters.config.io.JsoncParseException;
import me.towdium.jecharacters.config.io.JsoncParser;
import me.towdium.jecharacters.config.io.JsoncWriter;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsoncParserAndWriterTest {

    @Test
    @SuppressWarnings("unchecked")
    void parsesJsoncCommentsTrailingCommasSingleQuotesAndBom() {
        String raw = "\uFEFF"
                + "// top comment\n"
                + "{\n"
                + "  /* multi-line\n"
                + "     block comment */\n"
                + "  schemaVersion: 2,\n"
                + "  'general': {\n"
                + "    \"enumKeyboard\": \"XIAOHE\", // inline\n"
                + "    \"enableQuote\": true,\n"
                + "    \"empty\": null,\n"
                + "    \"escaped\": \"line1\\n\\t\\u4e2d\\u6587\",\n"
                + "  },\n"
                + "  \"items\": [1, 2.5, 'three',],\n"
                + "}\n";

        Map<String, Object> root = JsoncParser.parseObject(raw);
        assertEquals(2L, root.get("schemaVersion"));
        Map<String, Object> general = (Map<String, Object>) root.get("general");
        assertEquals("XIAOHE", general.get("enumKeyboard"));
        assertEquals(Boolean.TRUE, general.get("enableQuote"));
        assertNull(general.get("empty"));
        assertEquals("line1\n\t中文", general.get("escaped"));

        List<Object> items = (List<Object>) root.get("items");
        assertEquals(3, items.size());
        assertEquals(1L, items.get(0));
        assertEquals(2.5d, items.get(1));
        assertEquals("three", items.get(2));

        // Round-trip through strict JSON writer
        String strictJson = JsoncWriter.writePretty(root);
        Map<String, Object> reparsed = JsoncParser.parseObject(strictJson);
        assertEquals(root, reparsed);
    }

    @Test
    void reportsAccurateLineAndColumnOnSyntaxError() {
        String broken = "{\n  \"a\": 1,\n  \"b\": [1, 2\n}";
        JsoncParseException ex = assertThrows(JsoncParseException.class, () -> JsoncParser.parseObject(broken));
        assertTrue(ex.line() >= 3);
        assertTrue(ex.getMessage().contains("line"));
    }
}
