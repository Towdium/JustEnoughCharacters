package me.towdium.jecharacters.ui.spi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Platform/version SPI for font metrics and text wrapping.
 * Rendering itself is batched through {@link UiRenderBridge#submitFrame}.
 */
public interface UiFontBridge {

    int measureWidth(String text);

    int lineHeight();

    default String trimToWidth(String text, int maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 0) {
            return "";
        }
        if (measureWidth(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int ellipsisWidth = measureWidth(ellipsis);
        if (maxWidth <= ellipsisWidth) {
            return "";
        }
        int target = maxWidth - ellipsisWidth;
        int len = text.length();
        int lo = 0;
        int hi = len;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (measureWidth(text.substring(0, mid)) <= target) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        return text.substring(0, lo) + ellipsis;
    }

    default List<String> wrapLines(String text, int maxWidth) {
        if (text == null || text.isEmpty()) {
            return Collections.emptyList();
        }
        if (maxWidth <= 0) {
            return Collections.singletonList(text);
        }
        List<String> result = new ArrayList<String>();
        String[] paragraphs = text.split("\n", -1);
        for (String paragraph : paragraphs) {
            if (paragraph.isEmpty()) {
                result.add("");
                continue;
            }
            StringBuilder current = new StringBuilder();
            for (int i = 0; i < paragraph.length(); ) {
                int cp = paragraph.codePointAt(i);
                int charCount = Character.charCount(cp);
                String ch = paragraph.substring(i, i + charCount);
                String candidate = current.toString() + ch;
                if (current.length() > 0 && measureWidth(candidate) > maxWidth) {
                    result.add(current.toString());
                    current.setLength(0);
                    current.append(ch);
                } else {
                    current.append(ch);
                }
                i += charCount;
            }
            if (current.length() > 0) {
                result.add(current.toString());
            }
        }
        return result;
    }
}
