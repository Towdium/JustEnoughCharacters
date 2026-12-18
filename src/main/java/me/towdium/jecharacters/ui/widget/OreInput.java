package me.towdium.jecharacters.ui.widget;

import me.towdium.jecharacters.ui.core.InputModifiers;
import me.towdium.jecharacters.ui.core.KeyCodes;
import me.towdium.jecharacters.ui.core.OreWidget;
import me.towdium.jecharacters.ui.core.Rect;
import me.towdium.jecharacters.ui.core.UiContext;
import me.towdium.jecharacters.ui.core.UiSound;
import me.towdium.jecharacters.ui.render.DrawList;
import me.towdium.jecharacters.ui.render.SpriteId;
import me.towdium.jecharacters.ui.theme.OreTheme;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * L2 Atomic Control: Cross-version OreUI text input widget.
 * Supports Unicode/IME character input, caret navigation, selection, clipboard copy/cut/paste,
 * horizontal scrolling, optional leading icon, placeholder, and clear button.
 */
public final class OreInput extends OreWidget {

    private String value = "";
    private String placeholder = "";
    private int maxLength = 256;
    private int cursor = 0;
    private int selectionAnchor = 0;
    private int scrollOffsetPx = 0;
    private boolean clearable = true;
    @Nullable
    private SpriteId leadingIcon;
    @Nullable
    private Consumer<String> onChange;
    @Nullable
    private Consumer<String> onSubmit;

    public OreInput(String placeholder) {
        this.placeholder = placeholder;
    }

    public OreInput leadingIcon(@Nullable SpriteId icon) {
        this.leadingIcon = icon;
        return this;
    }

    public OreInput clearable(boolean clearable) {
        this.clearable = clearable;
        return this;
    }

    public OreInput maxLength(int maxLength) {
        this.maxLength = maxLength;
        return this;
    }

    public OreInput onChange(@Nullable Consumer<String> onChange) {
        this.onChange = onChange;
        return this;
    }

    public OreInput onSubmit(@Nullable Consumer<String> onSubmit) {
        this.onSubmit = onSubmit;
        return this;
    }

    public String value() {
        return value;
    }

    public void setValue(String newValue) {
        String sanitized = newValue == null ? "" : newValue;
        if (sanitized.length() > maxLength) {
            sanitized = sanitized.substring(0, maxLength);
        }
        this.value = sanitized;
        this.cursor = Math.min(this.cursor, this.value.length());
        this.selectionAnchor = this.cursor;
    }

    public void setPlaceholder(String placeholder) {
        this.placeholder = placeholder == null ? "" : placeholder;
    }

    private Rect clearButtonRect() {
        if (!clearable || value.isEmpty() || bounds.w < 36) {
            return Rect.EMPTY;
        }
        int sz = 12;
        return new Rect(bounds.right() - sz - 4, bounds.y + (bounds.h - sz) / 2, sz, sz);
    }

    private Rect textViewportRect() {
        int leftPad = leadingIcon != null ? 18 : 6;
        int rightPad = clearButtonRect().isEmpty() ? 6 : 18;
        return new Rect(bounds.x + leftPad, bounds.y + 2, Math.max(4, bounds.w - leftPad - rightPad), Math.max(4, bounds.h - 4));
    }

    @Override
    public void render(UiContext ctx, DrawList draw, double mouseX, double mouseY) {
        if (!visible || bounds.isEmpty()) {
            return;
        }
        OreTheme t = ctx.theme();
        int borderColor = focused ? t.info : t.ctrlBorder;

        // Crisp 1px CalculatorCirrus SearchFieldTexture geometry
        draw.fillRect(bounds, borderColor);
        if (bounds.w > 2 && bounds.h > 2) {
            draw.fillRect(bounds.x + 1, bounds.y + 1, bounds.w - 2, bounds.h - 2, t.inputBg);
            draw.fillRect(bounds.x + 1, bounds.y + 1, bounds.w - 2, 1f, t.inputTopShadow);
            draw.fillRect(bounds.x + 1, bounds.y + 1, 1f, bounds.h - 2, t.inputTopShadow);
            draw.fillRect(bounds.x + 1, bounds.y + bounds.h - 2, bounds.w - 2, 1f, t.inputBottomLip);
        }

        if (leadingIcon != null) {
            SpriteId themed = leadingIcon.forSurface(t.isDark());
            int ih = draw.spriteRegion(themed).height();
            draw.drawSpriteNative(themed, bounds.x + 5, bounds.y + (bounds.h - ih) / 2, 0xCCFFFFFF);
        }

        Rect textRect = textViewportRect();
        ensureCursorVisible(ctx, textRect.w);

        draw.pushScissor(textRect);
        int textY = bounds.y + (bounds.h - draw.font().lineHeight()) / 2 + 1;
        int drawX = textRect.x - scrollOffsetPx;

        if (value.isEmpty() && !placeholder.isEmpty()) {
            draw.drawText(placeholder, textRect.x, textY, t.muted, false);
        } else {
            // Selection highlight
            if (focused && selectionAnchor != cursor) {
                int selStart = Math.min(selectionAnchor, cursor);
                int selEnd = Math.max(selectionAnchor, cursor);
                int sx0 = drawX + draw.font().measureWidth(value.substring(0, selStart));
                int sx1 = drawX + draw.font().measureWidth(value.substring(0, selEnd));
                draw.fillRect(sx0, textRect.y + 1, Math.max(1, sx1 - sx0), textRect.h - 2, t.accentSoft | 0x66000000);
            }
            draw.drawText(value, drawX, textY, enabled ? t.ink : t.muted, false);
        }

        // Caret blink
        if (focused && enabled) {
            boolean caretVisible = ((int) (ctx.elapsedSeconds() * 2.2f) % 2) == 0;
            if (caretVisible) {
                int cx = drawX + draw.font().measureWidth(value.substring(0, cursor));
                draw.fillRect(cx, textRect.y + 2, 1f, Math.max(8, textRect.h - 4), t.ink);
            }
        }
        draw.popScissor();

        Rect clearRect = clearButtonRect();
        if (!clearRect.isEmpty()) {
            boolean hov = clearRect.contains(mouseX, mouseY);
            draw.drawSpriteNativeCentered(SpriteId.ICON_CLOSE.forSurface(t.isDark()), clearRect, hov ? 0xFFFFFFFF : 0xAAFFFFFF);
        }
    }

    private void ensureCursorVisible(UiContext ctx, int viewportW) {
        int cursorPx = ctx.font().measureWidth(value.substring(0, cursor));
        if (cursorPx - scrollOffsetPx > viewportW - 4) {
            scrollOffsetPx = Math.max(0, cursorPx - viewportW + 8);
        } else if (cursorPx < scrollOffsetPx) {
            scrollOffsetPx = Math.max(0, cursorPx - 4);
        }
        int totalW = ctx.font().measureWidth(value);
        if (totalW <= viewportW) {
            scrollOffsetPx = 0;
        }
    }

    @Override
    public boolean mouseDown(UiContext ctx, double mouseX, double mouseY, int button, int mods) {
        if (!visible || !enabled || button != 0 || !bounds.contains(mouseX, mouseY)) {
            return false;
        }
        ctx.setFocused(this);

        Rect clearRect = clearButtonRect();
        if (!clearRect.isEmpty() && clearRect.contains(mouseX, mouseY)) {
            setValue("");
            ctx.playSound(UiSound.CLICK);
            notifyChange();
            return true;
        }

        // Place caret nearest to click X
        Rect textRect = textViewportRect();
        int relX = (int) Math.round(mouseX - textRect.x) + scrollOffsetPx;
        int bestIdx = value.length();
        int bestDist = Integer.MAX_VALUE;
        for (int i = 0; i <= value.length(); i++) {
            int w = ctx.font().measureWidth(value.substring(0, i));
            int d = Math.abs(w - relX);
            if (d < bestDist) {
                bestDist = d;
                bestIdx = i;
            }
        }
        cursor = bestIdx;
        if (!InputModifiers.hasShift(mods)) {
            selectionAnchor = cursor;
        }
        return true;
    }

    @Override
    public boolean keyDown(UiContext ctx, int keyCode, int mods) {
        if (!focused || !enabled) {
            return false;
        }
        boolean ctrl = InputModifiers.hasControlOrSuper(mods);
        boolean shift = InputModifiers.hasShift(mods);

        if (ctrl) {
            if (keyCode == KeyCodes.A) {
                selectionAnchor = 0;
                cursor = value.length();
                return true;
            }
            if (keyCode == KeyCodes.C) {
                String sel = selectedText();
                if (!sel.isEmpty()) {
                    ctx.host().setClipboard(sel);
                }
                return true;
            }
            if (keyCode == KeyCodes.X) {
                String sel = selectedText();
                if (!sel.isEmpty()) {
                    ctx.host().setClipboard(sel);
                    deleteSelection();
                    notifyChange();
                }
                return true;
            }
            if (keyCode == KeyCodes.V) {
                String clip = ctx.host().getClipboard();
                if (clip != null && !clip.isEmpty()) {
                    insertText(clip.replace("\r", "").replace("\n", " "));
                    notifyChange();
                }
                return true;
            }
        }

        if (keyCode == KeyCodes.LEFT) {
            if (!shift && selectionAnchor != cursor) {
                cursor = Math.min(cursor, selectionAnchor);
                selectionAnchor = cursor;
            } else if (cursor > 0) {
                cursor--;
                if (!shift) selectionAnchor = cursor;
            }
            return true;
        }
        if (keyCode == KeyCodes.RIGHT) {
            if (!shift && selectionAnchor != cursor) {
                cursor = Math.max(cursor, selectionAnchor);
                selectionAnchor = cursor;
            } else if (cursor < value.length()) {
                cursor++;
                if (!shift) selectionAnchor = cursor;
            }
            return true;
        }
        if (keyCode == KeyCodes.HOME) {
            cursor = 0;
            if (!shift) selectionAnchor = cursor;
            return true;
        }
        if (keyCode == KeyCodes.END) {
            cursor = value.length();
            if (!shift) selectionAnchor = cursor;
            return true;
        }
        if (keyCode == KeyCodes.BACKSPACE) {
            if (selectionAnchor != cursor) {
                deleteSelection();
                notifyChange();
            } else if (cursor > 0) {
                value = value.substring(0, cursor - 1) + value.substring(cursor);
                cursor--;
                selectionAnchor = cursor;
                notifyChange();
            }
            return true;
        }
        if (keyCode == KeyCodes.DELETE) {
            if (selectionAnchor != cursor) {
                deleteSelection();
                notifyChange();
            } else if (cursor < value.length()) {
                value = value.substring(0, cursor) + value.substring(cursor + 1);
                notifyChange();
            }
            return true;
        }
        if (KeyCodes.isEnter(keyCode)) {
            if (onSubmit != null) {
                onSubmit.accept(value);
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean charTyped(UiContext ctx, char chr, int mods) {
        if (!focused || !enabled) {
            return false;
        }
        if (chr < 32 || chr == 127) {
            return false;
        }
        insertText(String.valueOf(chr));
        notifyChange();
        return true;
    }

    private String selectedText() {
        int a = Math.min(selectionAnchor, cursor);
        int b = Math.max(selectionAnchor, cursor);
        return value.substring(a, b);
    }

    private void deleteSelection() {
        int a = Math.min(selectionAnchor, cursor);
        int b = Math.max(selectionAnchor, cursor);
        value = value.substring(0, a) + value.substring(b);
        cursor = a;
        selectionAnchor = a;
    }

    private void insertText(String insert) {
        if (selectionAnchor != cursor) {
            deleteSelection();
        }
        int remaining = maxLength - value.length();
        if (remaining <= 0) {
            return;
        }
        String chunk = insert.length() > remaining ? insert.substring(0, remaining) : insert;
        value = value.substring(0, cursor) + chunk + value.substring(cursor);
        cursor += chunk.length();
        selectionAnchor = cursor;
    }

    private void notifyChange() {
        if (onChange != null) {
            onChange.accept(value);
        }
    }
}
