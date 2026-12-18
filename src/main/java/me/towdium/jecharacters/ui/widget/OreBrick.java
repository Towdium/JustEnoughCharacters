package me.towdium.jecharacters.ui.widget;

import me.towdium.jecharacters.ui.core.Rect;
import me.towdium.jecharacters.ui.render.DrawList;
import me.towdium.jecharacters.ui.theme.OreBrickPalette;
import me.towdium.jecharacters.ui.theme.OreMotion;
import me.towdium.jecharacters.ui.theme.OreTheme;

/**
 * L1 Base Primitive: OreBrick — faithful 1:2 Minecraft port of vfyjxf/OreWidget's {@code .ore-brick}.
 *
 * <p>Exact 3-layer anatomy:</p>
 * <ul>
 *   <li>Fixed outer bounding box & bottom baseline (0px layout shift on press).</li>
 *   <li>Clearly visible two-tone extruded 3D bottom lip ({@code lipMid} + {@code lipDeep})
 *       wrapped by a 1px dark outer base border.</li>
 *   <li>Upper keycap with 1px dark outer border, full 4-sided 1px bright inner rim, and face fill
 *       that translates smoothly downward along Y into the lip cavity when pressed.</li>
 *   <li>Disabled bricks preserve their dark semantic border (never swapped to gray).</li>
 * </ul>
 */
public final class OreBrick {

    public enum LipSize {
        NONE(0, 0),
        SM(3, 2),
        MD(4, 3),
        LG(5, 4);

        /** Visible two-tone lip height above the 1px bottom border. */
        public final int px;
        /** Cap press travel (smaller than px so a 1px pressed base always remains anchored). */
        public final int pressTravel;

        LipSize(int px, int pressTravel) {
            this.px = px;
            this.pressTravel = pressTravel;
        }
    }

    private OreBrick() {
    }

    public static Rect draw(
            DrawList draw,
            OreTheme theme,
            Rect bounds,
            OreTheme.BrickTone tone,
            LipSize lip,
            float hoverProgress,
            float pressProgress,
            boolean selected,
            boolean disabled,
            boolean showBottomBar,
            int bottomBarArgb,
            boolean showLed,
            int ledArgb
    ) {
        return draw(draw, theme, bounds, tone, lip, hoverProgress, pressProgress, selected, disabled,
                showBottomBar, bottomBarArgb, showLed, ledArgb, false);
    }

    public static Rect draw(
            DrawList draw,
            OreTheme theme,
            Rect bounds,
            OreTheme.BrickTone tone,
            LipSize lip,
            float hoverProgress,
            float pressProgress,
            boolean selected,
            boolean disabled,
            boolean showBottomBar,
            int bottomBarArgb,
            boolean showLed,
            int ledArgb,
            boolean flushPress
    ) {
        if (bounds.isEmpty()) {
            return bounds;
        }

        int x = bounds.x;
        int y = bounds.y;
        int w = bounds.w;
        int h = bounds.h;

        float clampedHover = disabled ? 0f : OreMotion.clamp01(hoverProgress);
        float clampedPress = OreMotion.clamp01(pressProgress);

        if (tone == OreTheme.BrickTone.GHOST) {
            if (clampedHover > 0.02f || selected) {
                int bg = selected ? theme.bgElevated : OreMotion.withAlpha(theme.bgElevated, clampedHover * 0.85f);
                draw.fillRect(x, y, w, h, bg);
                int bdr = selected ? theme.contourWhite : OreMotion.withAlpha(theme.ruleColor, clampedHover);
                draw.drawBorder(x, y, w, h, 1f, bdr);
            }
            if (showBottomBar) {
                draw.drawBottomShortBarCentered(x, y, w, h, 1f, bottomBarArgb);
            }
            return new Rect(x + 1, y + 1, Math.max(0, w - 2), Math.max(0, h - 2));
        }

        // Clamp lip to fit small heights gracefully while always keeping a visible 3D base when lip != NONE
        int lipPx = lip.px;
        if (lipPx > 0 && h < lipPx + 10) {
            lipPx = Math.max(2, h - 10);
        }
        int maxTravel = flushPress ? lipPx : Math.min(lip.pressTravel, Math.max(0, lipPx - 1));
        int capShiftY = Math.round(maxTravel * clampedPress);

        OreBrickPalette p = theme.palette(tone);
        int borderColor = OreMotion.lerpArgb(p.border, theme.contourWhite, clampedHover * 0.85f);
        int faceColor = OreMotion.lerpArgb(p.face, p.faceHover, clampedHover);
        int rimColor = OreMotion.lerpArgb(p.rim, p.rimHover, clampedHover);
        int lipMidColor = OreMotion.lerpArgb(p.lipMid, p.lipMidHover, clampedHover);
        int lipDeepColor = OreMotion.lerpArgb(p.lipDeep, p.lipDeepHover, clampedHover);

        if (clampedPress > 0.5f) {
            float pt = (clampedPress - 0.5f) * 2f;
            faceColor = OreMotion.lerpArgb(faceColor, p.faceActive, pt * 0.45f);
            rimColor = OreMotion.lerpArgb(rimColor, p.rim, pt * 0.25f);
        }
        if (disabled) {
            // Preserve authentic dark semantic border (never swap to light gray); softly mute fill
            borderColor = p.border;
            faceColor = OreMotion.lerpArgb(faceColor, theme.bgPanel, 0.42f);
            rimColor = OreMotion.lerpArgb(rimColor, theme.bgPanel, 0.45f);
            lipMidColor = OreMotion.lerpArgb(lipMidColor, theme.bgPanel, 0.42f);
            lipDeepColor = OreMotion.lerpArgb(lipDeepColor, theme.bgPanel, 0.42f);
        }

        // Outer box is strictly locked to [y, y + h].
        // Cap occupies [capY, capBottom] where capBottom = y + h - 1 - visibleLipH.
        // Fixed 3D lip occupies [capBottom, y + h - 1], and bottom 1px border is locked at y + h - 1.
        int capH = Math.max(6, h - lipPx - (lipPx > 0 ? 1 : 0));
        int capY = y + capShiftY;
        int capBottom = capY + capH;
        int baseBottom = y + h;

        // 1. Fixed outer frame & 3D bottom lip base (strictly anchored at baseBottom)
        int visibleLipH = Math.max(0, (baseBottom - 1) - capBottom);
        draw.fillRect(x, capY, w, baseBottom - capY, borderColor);

        if (w > 2 && visibleLipH > 0) {
            int ix = x + 1;
            int iw = w - 2;
            int deepH = visibleLipH >= 3 ? 1 : (visibleLipH == 2 ? 1 : 0);
            int midH = visibleLipH - deepH;
            if (midH > 0) {
                draw.fillRect(ix, capBottom, iw, midH, lipMidColor);
            }
            if (deepH > 0) {
                draw.fillRect(ix, capBottom + midH, iw, deepH, lipDeepColor);
            }
            if (showLed && visibleLipH >= 2) {
                int ledW = Math.max(10, Math.min(24, iw / 2));
                draw.fillRect(ix + (iw - ledW) / 2, capBottom + visibleLipH - 1, ledW, 1f, ledArgb);
            }
        }

        // 2. Keycap interior (with full 4-sided 1px bright inner rim matching OreWidget .ore-brick__cap)
        int innerX = x + 1;
        int innerY = capY + 1;
        int innerW = w - 2;
        int innerH = (lipPx > 0 ? capH - 1 : capH - 2);
        if (innerW > 0 && innerH > 0) {
            draw.fillRect(innerX, innerY, innerW, innerH, faceColor);
            // 4-sided crisp bright inner rim
            draw.fillRect(innerX, innerY, innerW, 1f, rimColor); // top
            draw.fillRect(innerX, innerY, 1f, innerH, rimColor); // left
            draw.fillRect(innerX + innerW - 1, innerY, 1f, innerH, rimColor); // right
            if (innerH >= 3) {
                draw.fillRect(innerX, innerY + innerH - 1, innerW, 1f, rimColor); // bottom cap bevel
            }
        }

        // 3. Optional centered bottom short accent bar inside the cap (OreWidget Rule #2)
        if (showBottomBar && innerW > 4 && innerH > 4) {
            draw.drawBottomShortBarCentered(innerX, innerY, innerW, innerH, 1f, bottomBarArgb);
        }

        return new Rect(innerX, innerY, Math.max(0, innerW), Math.max(0, innerH));
    }
}
