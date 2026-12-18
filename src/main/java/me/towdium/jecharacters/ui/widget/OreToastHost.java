package me.towdium.jecharacters.ui.widget;

import me.towdium.jecharacters.ui.core.Rect;
import me.towdium.jecharacters.ui.core.UiContext;
import me.towdium.jecharacters.ui.render.DrawList;
import me.towdium.jecharacters.ui.render.RenderLayer;
import me.towdium.jecharacters.ui.render.SpriteId;
import me.towdium.jecharacters.ui.theme.OreMotion;
import me.towdium.jecharacters.ui.theme.OreTheme;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * L3 Feedback Overlay: Opaque OreUI Toast Stack.
 * Follows OreWidget Toast rules: opaque OreUI surface, recessed icon slot,
 * bottom countdown accent bar (NO left vertical stripe), smooth enter/exit animation.
 */
public final class OreToastHost {

    public enum Tone {
        INFO,
        SUCCESS,
        WARNING,
        DANGER
    }

    private static final class Entry {
        final Tone tone;
        final String message;
        final float duration;
        float elapsed;
        float visibility;

        Entry(Tone tone, String message, float duration) {
            this.tone = tone;
            this.message = message;
            this.duration = duration;
        }
    }

    private final List<Entry> entries = new ArrayList<Entry>();

    public void push(Tone tone, String message, float durationSeconds) {
        if (message == null || message.isEmpty()) {
            return;
        }
        if (entries.size() >= 4) {
            entries.remove(0);
        }
        entries.add(new Entry(tone, message, Math.max(1.5f, durationSeconds)));
    }

    public void tick(float dtSeconds, boolean reducedMotion) {
        Iterator<Entry> it = entries.iterator();
        while (it.hasNext()) {
            Entry e = it.next();
            e.elapsed += dtSeconds;
            boolean leaving = e.elapsed >= e.duration;
            float targetVis = leaving ? 0f : 1f;
            e.visibility = OreMotion.approach(e.visibility, targetVis, dtSeconds, 14f, reducedMotion);
            if (leaving && e.visibility <= 0.02f) {
                it.remove();
            }
        }
    }

    public void render(UiContext ctx, DrawList draw) {
        if (entries.isEmpty()) {
            return;
        }
        OreTheme t = ctx.theme();
        int maxW = Math.min(240, ctx.viewportWidth() - 20);
        int baseX = ctx.viewportWidth() - maxW - 10;
        int curBottomY = ctx.viewportHeight() - 34;

        draw.pushLayer(RenderLayer.TOAST);
        for (int i = entries.size() - 1; i >= 0; i--) {
            Entry e = entries.get(i);
            int h = 25;
            int slideX = Math.round((1f - OreMotion.easeOutCubic(e.visibility)) * 24f);
            int x = baseX + slideX;
            int y = curBottomY - h;

            OreSurface.draw(draw, t, new Rect(x, y, maxW, h), OreSurface.Variant.ELEVATED);

            // Recessed icon well + 1:1 native icon
            int wellX = x + 5;
            int wellY = y + 4;
            Rect well = new Rect(wellX, wellY, 16, 16);
            draw.fillRect(well, t.bgInset);
            draw.drawBorder(well.x, well.y, well.w, well.h, 1f, t.ctrlBorder);
            draw.drawSpriteNativeCentered(iconFor(e.tone).forSurface(t.isDark()), well, 0xFFFFFFFF);

            // Message
            String text = draw.font().trimToWidth(e.message, maxW - 30);
            int textY = y + (h - 2 - draw.font().lineHeight()) / 2 + 1;
            draw.drawText(text, wellX + 21, textY, t.ink, false);

            // Bottom countdown bar (OreWidget rule: bottom indicator, NO left stripe)
            float remaining = OreMotion.clamp01(1f - (e.elapsed / e.duration));
            int barW = Math.round((maxW - 2) * remaining);
            if (barW > 0) {
                draw.fillRect(x + 1, y + h - 3, barW, 2f, accentColor(t, e.tone));
            }

            curBottomY = y - 6;
        }
        draw.popLayer();
    }

    private SpriteId iconFor(Tone tone) {
        switch (tone) {
            case SUCCESS:
                return SpriteId.ICON_CHECK;
            case WARNING:
            case DANGER:
                return SpriteId.ICON_WARNING;
            case INFO:
            default:
                return SpriteId.ICON_INFO;
        }
    }

    private int accentColor(OreTheme t, Tone tone) {
        switch (tone) {
            case SUCCESS:
                return t.success;
            case WARNING:
                return t.warning;
            case DANGER:
                return t.danger;
            case INFO:
            default:
                return t.info;
        }
    }
}
