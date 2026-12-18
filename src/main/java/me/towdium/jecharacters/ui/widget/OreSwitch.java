package me.towdium.jecharacters.ui.widget;

import me.towdium.jecharacters.ui.core.KeyCodes;
import me.towdium.jecharacters.ui.core.OreWidget;
import me.towdium.jecharacters.ui.core.UiContext;
import me.towdium.jecharacters.ui.core.UiSound;
import me.towdium.jecharacters.ui.render.DrawList;
import me.towdium.jecharacters.ui.theme.OreMotion;
import me.towdium.jecharacters.ui.theme.OreTheme;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * L2 Atomic Control: Faithful 1:2 port of vfyjxf/OreWidget's stepped {@code OreSwitch} (32x16).
 *
 * <p>Exact OreWidget geometry:</p>
 * <ul>
 *   <li>Bottom-aligned recessed track ({@code 32x13}) with 1px border, 2px top inner shadow, 1px bottom lip,
 *       and Bedrock {@code |} (with drop shadow) / {@code O} glyphs.</li>
 *   <li>Taller 3D stepped thumb ({@code 16x16}) whose bottom edge is flush with the track bottom while its
 *       cap rises 3px above the track, featuring a full 4-sided 1px rim, twin embossed shadow+highlight grip
 *       ridges, a 3px two-tone bottom lip, and a rigidly attached 2px cast shadow on the track side.</li>
 * </ul>
 */
public final class OreSwitch extends OreWidget {

    public static final int DEFAULT_WIDTH = 32;
    public static final int DEFAULT_HEIGHT = 16;

    private boolean checked;
    @Nullable
    private Consumer<Boolean> onChange;
    private float slideProgress;
    private float hoverProgress;

    public OreSwitch(boolean checked, @Nullable Consumer<Boolean> onChange) {
        this.checked = checked;
        this.slideProgress = checked ? 1f : 0f;
        this.onChange = onChange;
    }

    public boolean checked() {
        return checked;
    }

    public void setChecked(boolean checked) {
        this.checked = checked;
    }

    public void setOnChange(@Nullable Consumer<Boolean> onChange) {
        this.onChange = onChange;
    }

    @Override
    public void tick(UiContext ctx, float dtSeconds) {
        float targetSlide = checked ? 1f : 0f;
        float targetHover = (enabled && isHovered(ctx.mouseX(), ctx.mouseY())) ? 1f : 0f;
        slideProgress = OreMotion.approach(slideProgress, targetSlide, dtSeconds, 20f, ctx.reducedMotion());
        hoverProgress = OreMotion.approach(hoverProgress, targetHover, dtSeconds, 18f, ctx.reducedMotion());
    }

    @Override
    public void render(UiContext ctx, DrawList draw, double mouseX, double mouseY) {
        if (!visible || bounds.isEmpty()) {
            return;
        }
        OreTheme t = ctx.theme();
        int x = bounds.x;
        int y = bounds.y;
        int w = bounds.w;
        int h = bounds.h;

        // Track is strictly bottom-aligned (OreWidget: align-items: flex-end), 3px shorter than the stepped thumb
        int stepRise = Math.max(2, Math.min(3, h / 5));
        int trackY = y + stepRise;
        int trackH = Math.max(9, h - stepRise);

        int frameInk = OreMotion.lerpArgb(t.ctrlBorder, t.contourWhite, hoverProgress * 0.85f);

        int offBg = OreMotion.lerpArgb(t.trackOffBg, t.trackOffBgHover, hoverProgress);
        int onBg = OreMotion.lerpArgb(t.trackOnBg, t.trackOnBgHover, hoverProgress);
        int trackBg = OreMotion.lerpArgb(offBg, onBg, slideProgress);
        int trackTop = OreMotion.lerpArgb(t.trackOffTop, t.trackOnTop, slideProgress);
        int trackBot = OreMotion.lerpArgb(t.trackOffBot, t.trackOnBot, slideProgress);

        // 1. Recessed Track
        draw.fillRect(x, trackY, w, trackH, frameInk);
        if (w > 2 && trackH > 2) {
            draw.fillRect(x + 1, trackY + 1, w - 2, trackH - 2, trackBg);
            // OreWidget recessed track inner shadows (2px top shadow + 1px bottom lip)
            draw.fillRect(x + 1, trackY + 1, w - 2, 2f, trackTop);
            draw.fillRect(x + 1, trackY + trackH - 2, w - 2, 1f, trackBot);
        }

        // 2. Bedrock "|" (ON, left) and "O" (OFF, right) glyphs inside track
        int glyphCenterY = trackY + 1 + (trackH - 2) / 2;
        if (slideProgress > 0.05f) {
            int gxOn = x + 7;
            int onGlyph = OreMotion.withAlpha(0xFFF5F8FA, slideProgress);
            int onShadow = OreMotion.withAlpha(t.trackOnTop, slideProgress);
            draw.fillRect(gxOn, glyphCenterY - 2, 1f, 5f, onGlyph);
            draw.fillRect(gxOn, glyphCenterY + 3, 1f, 1f, onShadow);
        }
        if (slideProgress < 0.95f) {
            int gxOff = x + w - 8;
            int ringInk = OreMotion.withAlpha(t.trackOffGlyph, 1f - slideProgress);
            draw.fillRect(gxOff - 2, glyphCenterY - 2, 5f, 1f, ringInk);
            draw.fillRect(gxOff - 2, glyphCenterY + 2, 5f, 1f, ringInk);
            draw.fillRect(gxOff - 2, glyphCenterY - 1, 1f, 3f, ringInk);
            draw.fillRect(gxOff + 2, glyphCenterY - 1, 1f, 3f, ringInk);
        }

        // 3. Taller Stepped 3D Thumb (bottom flush with track bottom, top rises stepRise above track!)
        int thumbW = Math.max(14, w / 2);
        int travel = Math.max(0, w - thumbW);
        int thumbX = x + Math.round(travel * OreMotion.easeOutCubic(slideProgress));
        int thumbY = y;
        int thumbH = h;

        // Rigidly attached cast shadow on the exposed track side (OreWidget ::before / ::after)
        int shadowH = Math.max(2, trackH - 2);
        if (slideProgress > 0.1f && thumbX > x + 2) {
            draw.fillRect(thumbX - 2, trackY + 1, 2f, shadowH, OreMotion.withAlpha(t.trackOnTop, slideProgress * 0.85f));
        }
        if (slideProgress < 0.9f && thumbX + thumbW < x + w - 2) {
            draw.fillRect(thumbX + thumbW, trackY + 1, 2f, shadowH, OreMotion.withAlpha(t.trackOffTop, (1f - slideProgress) * 0.85f));
        }

        int thumbFace = OreMotion.lerpArgb(t.thumbFace, t.thumbFaceHover, hoverProgress);
        int thumbRim = OreMotion.lerpArgb(t.thumbRim, t.thumbRimHover, hoverProgress);

        // Thumb outer frame
        draw.fillRect(thumbX, thumbY, thumbW, thumbH, frameInk);
        if (thumbW > 2 && thumbH > 6) {
            int ix = thumbX + 1;
            int iy = thumbY + 1;
            int iw = thumbW - 2;
            int lipH = thumbH >= 14 ? 3 : 2;
            int capH = thumbH - 2 - lipH;

            // Two-tone 3D bottom lip (.ore-thumb__lip)
            int lipY = iy + capH;
            int deepH = 1;
            int midH = Math.max(1, lipH - deepH);
            draw.fillRect(ix, lipY, iw, midH, t.thumbLipMid);
            draw.fillRect(ix, lipY + midH, iw, deepH, t.thumbLipDeep);

            // Thumb cap with full 4-sided 1px bright inner rim (.ore-thumb__cap)
            draw.fillRect(ix, iy, iw, capH, thumbFace);
            draw.fillRect(ix, iy, iw, 1f, thumbRim);
            draw.fillRect(ix, iy, 1f, capH, thumbRim);
            draw.fillRect(ix + iw - 1, iy, 1f, capH, thumbRim);
            draw.fillRect(ix, iy + capH - 1, iw, 1f, thumbRim);

            // Twin embossed grip ridges (shadow + highlight pair, matching .ore-thumb__grip)
            if (iw >= 10 && capH >= 7) {
                int cx = ix + iw / 2;
                int gripY = iy + 2;
                int gripH = capH - 4;
                draw.fillRect(cx - 3, gripY, 1f, gripH, t.thumbGripShadow);
                draw.fillRect(cx - 2, gripY, 1f, gripH, t.thumbGripHighlight);
                draw.fillRect(cx + 1, gripY, 1f, gripH, t.thumbGripShadow);
                draw.fillRect(cx + 2, gripY, 1f, gripH, t.thumbGripHighlight);
            }
        }

        if (tooltip != null && isHovered(mouseX, mouseY)) {
            ctx.requestTooltip(tooltip, (int) mouseX, (int) mouseY);
        }
    }

    private void toggle(UiContext ctx) {
        if (!enabled) {
            return;
        }
        checked = !checked;
        ctx.playSound(checked ? UiSound.TOGGLE_ON : UiSound.TOGGLE_OFF);
        if (onChange != null) {
            onChange.accept(checked);
        }
    }

    @Override
    public boolean mouseDown(UiContext ctx, double mouseX, double mouseY, int button, int mods) {
        if (!visible || !enabled || button != 0 || !bounds.contains(mouseX, mouseY)) {
            return false;
        }
        ctx.setFocused(this);
        toggle(ctx);
        return true;
    }

    @Override
    public boolean keyDown(UiContext ctx, int keyCode, int mods) {
        if (focused && enabled && (KeyCodes.isEnter(keyCode) || keyCode == KeyCodes.SPACE)) {
            toggle(ctx);
            return true;
        }
        return false;
    }
}
