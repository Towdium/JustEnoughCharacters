package me.towdium.jecharacters.ui.widget;

import me.towdium.jecharacters.ui.core.Rect;
import me.towdium.jecharacters.ui.render.DrawList;
import me.towdium.jecharacters.ui.theme.OreTheme;

/**
 * L1 Base Primitive: OreSurface.
 * Crisp 1px-bordered Minecraft OreUI surfaces matching CalculatorCirrus OreUiTextures.
 */
public final class OreSurface {

    public enum Variant {
        PANEL,
        ELEVATED,
        CARD,
        WELL,
        HEADER,
        FOOTER
    }

    private OreSurface() {
    }

    public static void draw(DrawList draw, OreTheme theme, Rect r, Variant variant) {
        draw(draw, theme, r.x, r.y, r.w, r.h, variant);
    }

    public static void draw(DrawList draw, OreTheme theme, int x, int y, int w, int h, Variant variant) {
        if (w <= 0 || h <= 0) {
            return;
        }
        switch (variant) {
            case WELL:
                draw.fillRect(x, y, w, h, theme.ctrlBorder);
                if (w > 2 && h > 2) {
                    draw.fillRect(x + 1, y + 1, w - 2, h - 2, theme.bgInset);
                    draw.fillRect(x + 1, y + 1, w - 2, 1f, theme.inputTopShadow);
                    draw.fillRect(x + 1, y + 1, 1f, h - 2, theme.inputTopShadow);
                    draw.fillRect(x + 1, y + h - 2, w - 2, 1f, theme.inputBottomLip);
                }
                break;
            case HEADER:
                draw.fillRect(x, y, w, h, theme.bgHeader);
                draw.fillRect(x, y, w, 1f, theme.panelTopHi);
                draw.fillRect(x, y + h - 1, w, 1f, theme.outerFrame);
                break;
            case FOOTER:
                draw.fillRect(x, y, w, h, theme.bgFooter);
                draw.fillRect(x, y, w, 1f, theme.outerFrame);
                draw.fillRect(x, y + 1, w, 1f, theme.panelTopHi);
                break;
            case ELEVATED:
                draw.fillRect(x, y, w, h, theme.outerFrame);
                if (w > 2 && h > 2) {
                    int lh = h >= 8 ? 2 : 0;
                    int capH = h - 2 - lh;
                    if (lh > 0) {
                        draw.fillRect(x + 1, y + 1 + capH, w - 2, lh, theme.panelBotSh);
                    }
                    draw.fillRect(x + 1, y + 1, w - 2, capH, theme.bgElevated);
                    draw.fillRect(x + 1, y + 1, w - 2, 1f, theme.panelTopHi);
                    draw.fillRect(x + 1, y + 1, 1f, capH, theme.panelTopHi);
                    draw.fillRect(x + w - 2, y + 1, 1f, capH, theme.panelTopHi);
                }
                break;
            case CARD:
                draw.fillRect(x, y, w, h, theme.outerFrame);
                if (w > 2 && h > 2) {
                    draw.fillRect(x + 1, y + 1, w - 2, h - 2, theme.bgElevated);
                    draw.fillRect(x + 1, y + 1, w - 2, 1f, theme.panelTopHi);
                    draw.fillRect(x + 1, y + h - 2, w - 2, 1f, theme.panelBotSh);
                }
                break;
            case PANEL:
            default:
                draw.fillRect(x, y, w, h, theme.outerFrame);
                if (w > 2 && h > 2) {
                    draw.fillRect(x + 1, y + 1, w - 2, h - 2, theme.bgPanel);
                    draw.fillRect(x + 1, y + 1, w - 2, 1f, theme.panelTopHi);
                    draw.fillRect(x + 1, y + h - 2, w - 2, 1f, theme.panelBotSh);
                }
                break;
        }
    }
}
