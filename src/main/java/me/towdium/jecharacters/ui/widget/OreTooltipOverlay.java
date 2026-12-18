package me.towdium.jecharacters.ui.widget;

import me.towdium.jecharacters.ui.core.UiContext;
import me.towdium.jecharacters.ui.render.DrawList;
import me.towdium.jecharacters.ui.render.RenderLayer;
import me.towdium.jecharacters.ui.theme.OreTheme;

import java.util.List;

/**
 * L3 Overlay: Sleek CalculatorCirrus / OreUI dark slate tooltip rendered on {@link RenderLayer#TOOLTIP}.
 * Positioned cleanly below the cursor (flipping above when near the bottom edge) with drop shadow,
 * 1px crisp outer frame, subtle top highlight, and generous padding.
 */
public final class OreTooltipOverlay {

    private static final int MAX_WIDTH = 220;

    private OreTooltipOverlay() {
    }

    public static void render(UiContext ctx, DrawList draw) {
        String text = ctx.pendingTooltip();
        if (text == null || text.isEmpty()) {
            return;
        }
        OreTheme t = ctx.theme();
        List<String> lines = draw.font().wrapLines(text, MAX_WIDTH);
        if (lines.isEmpty()) {
            return;
        }

        int contentW = 0;
        for (String line : lines) {
            contentW = Math.max(contentW, draw.font().measureWidth(line));
        }
        int lineH = draw.font().lineHeight() + 2;
        int padX = 8;
        int padY = 5;
        int boxW = contentW + padX * 2;
        int boxH = lines.size() * lineH - 2 + padY * 2;

        // Default below cursor so the hovered widget stays completely unobstructed
        int x = ctx.tooltipX() + 8;
        int y = ctx.tooltipY() + 14;
        if (x + boxW > ctx.viewportWidth() - 6) {
            x = Math.max(6, ctx.viewportWidth() - boxW - 6);
        }
        if (x < 6) {
            x = 6;
        }
        if (y + boxH > ctx.viewportHeight() - 6) {
            y = Math.max(6, ctx.tooltipY() - boxH - 8);
        }

        draw.pushLayer(RenderLayer.TOOLTIP);

        // Soft drop shadow (CalculatorCirrus style)
        draw.fillRect(x + 2, y + 2, boxW, boxH, 0x6E000000);

        // Opaque dark slate card with 1px outer ink + 1px inner border & top highlight
        draw.fillRect(x, y, boxW, boxH, t.tooltipBorderOuter);
        draw.fillRect(x + 1, y + 1, boxW - 2, boxH - 2, 0xFA1B212D);
        draw.drawBorder(x + 1, y + 1, boxW - 2, boxH - 2, 1f, 0xFF3E495E);
        draw.fillRect(x + 2, y + 1, boxW - 4, 1f, 0xFF566580);

        for (int i = 0; i < lines.size(); i++) {
            draw.drawText(lines.get(i), x + padX, y + padY + i * lineH, t.tooltipText, false);
        }

        draw.popLayer();
    }
}
