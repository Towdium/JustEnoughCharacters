package me.towdium.jecharacters.ui.widget;

import me.towdium.jecharacters.ui.core.KeyCodes;
import me.towdium.jecharacters.ui.core.OreWidget;
import me.towdium.jecharacters.ui.core.Rect;
import me.towdium.jecharacters.ui.core.UiContext;
import me.towdium.jecharacters.ui.core.UiSound;
import me.towdium.jecharacters.ui.render.DrawList;
import me.towdium.jecharacters.ui.render.SpriteId;
import me.towdium.jecharacters.ui.render.SpriteRegion;
import me.towdium.jecharacters.ui.theme.OreBrickPalette;
import me.towdium.jecharacters.ui.theme.OreMotion;
import me.towdium.jecharacters.ui.theme.OreTheme;
import org.jetbrains.annotations.Nullable;

/**
 * L2 Atomic Control: OreButton built on crisp 1px OreBrick with 1:1 native pixel icon rendering.
 */
public class OreButton extends OreWidget {

    private String label;
    @Nullable
    private SpriteId icon;
    private OreTheme.BrickTone tone = OreTheme.BrickTone.NEUTRAL;
    private OreBrick.LipSize lip = OreBrick.LipSize.SM;
    private boolean selected = false;
    private boolean depressedWhenSelected = false;
    private boolean showBottomBarWhenSelected = true;
    private boolean alignLeft = false;
    @Nullable
    private Runnable onClick;

    private float hoverProgress = 0f;
    private float pressProgress = 0f;
    private boolean pointerPressed = false;

    public OreButton(String label, @Nullable Runnable onClick) {
        this.label = label;
        this.onClick = onClick;
    }

    public OreButton icon(@Nullable SpriteId icon) {
        this.icon = icon;
        return this;
    }

    /** Kept for source compatibility; icons always render crisp 1:1 native pixels. */
    public OreButton iconSize(int ignored) {
        return this;
    }

    public OreButton tone(OreTheme.BrickTone tone) {
        this.tone = tone;
        return this;
    }

    public OreButton lip(OreBrick.LipSize lip) {
        this.lip = lip;
        return this;
    }

    public OreButton selected(boolean selected) {
        this.selected = selected;
        return this;
    }

    public OreButton depressedWhenSelected(boolean depressedWhenSelected) {
        this.depressedWhenSelected = depressedWhenSelected;
        return this;
    }

    public OreButton showBottomBarWhenSelected(boolean show) {
        this.showBottomBarWhenSelected = show;
        return this;
    }

    public OreButton alignLeft(boolean alignLeft) {
        this.alignLeft = alignLeft;
        return this;
    }

    public OreButton withTooltip(@Nullable String tooltip) {
        this.tooltip = tooltip;
        return this;
    }

    public String label() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public void setOnClick(@Nullable Runnable onClick) {
        this.onClick = onClick;
    }

    public boolean isSelected() {
        return selected;
    }

    public float pressProgress() {
        return pressProgress;
    }

    @Override
    public void tick(UiContext ctx, float dtSeconds) {
        boolean hovered = enabled && isHovered(ctx.mouseX(), ctx.mouseY());
        float targetHover = hovered ? 1f : 0f;
        float targetPress = (pointerPressed && hovered) || (selected && depressedWhenSelected) ? 1f : 0f;
        hoverProgress = OreMotion.approach(hoverProgress, targetHover, dtSeconds, 20f, ctx.reducedMotion());
        pressProgress = OreMotion.approach(pressProgress, targetPress, dtSeconds, 26f, ctx.reducedMotion());
    }

    @Override
    public void render(UiContext ctx, DrawList draw, double mouseX, double mouseY) {
        if (!visible || bounds.isEmpty()) {
            return;
        }
        OreTheme theme = ctx.theme();
        boolean showBar = selected && showBottomBarWhenSelected;
        int barColor = tone == OreTheme.BrickTone.NEUTRAL || tone == OreTheme.BrickTone.GHOST ? theme.accent : theme.tabIndicator;

        Rect cap = OreBrick.draw(
                draw, theme, bounds, tone, lip,
                hoverProgress, pressProgress,
                selected, !enabled,
                showBar, barColor,
                false, 0
        );

        OreBrickPalette p = theme.palette(tone);
        int textColor = enabled ? (tone == OreTheme.BrickTone.GHOST ? theme.inkSecondary : p.text) : theme.muted;
        boolean textShadow = p.textShadow && enabled && tone != OreTheme.BrickTone.GHOST;
        boolean hasText = label != null && !label.isEmpty();

        // Dark icon glyph (white) on dark theme OR colored accent/primary/danger bricks; light glyph (dark slate) on light neutral/ghost/gold
        boolean useDarkIcon = theme.isDark()
                || tone == OreTheme.BrickTone.PRIMARY
                || tone == OreTheme.BrickTone.ACCENT
                || tone == OreTheme.BrickTone.REALMS
                || tone == OreTheme.BrickTone.DANGER;
        if (tone == OreTheme.BrickTone.GOLD) {
            useDarkIcon = false;
        }

        int barOffsetY = showBar ? -1 : 0;
        if (icon != null && !hasText) {
            SpriteId themedIcon = icon.forSurface(useDarkIcon);
            draw.drawSpriteNativeCentered(themedIcon, cap, enabled ? 0xFFFFFFFF : 0x77FFFFFF);
        } else if (icon != null) {
            SpriteId themedIcon = icon.forSurface(useDarkIcon);
            SpriteRegion reg = draw.spriteRegion(themedIcon);
            int iw = reg.width();
            int ih = reg.height();
            int gap = 4;
            int maxTextW = Math.max(0, cap.w - iw - gap - 8);
            String rendered = draw.font().trimToWidth(label, maxTextW);
            int actualTextW = draw.font().measureWidth(rendered);
            int totalW = iw + gap + actualTextW;
            int startX = alignLeft ? (cap.x + 5) : (cap.x + (cap.w - totalW) / 2);
            int iy = cap.y + (cap.h - ih) / 2 + barOffsetY;
            int ty = cap.y + (cap.h - draw.font().lineHeight()) / 2 + 1 + barOffsetY;
            draw.drawSprite(themedIcon, startX, iy, iw, ih, enabled ? 0xFFFFFFFF : 0x77FFFFFF);
            draw.drawText(rendered, startX + iw + gap, ty, textColor, textShadow);
        } else if (hasText) {
            int maxTextW = Math.max(0, cap.w - 6);
            String rendered = draw.font().trimToWidth(label, maxTextW);
            if (alignLeft) {
                int ty = cap.y + (cap.h - draw.font().lineHeight()) / 2 + 1 + barOffsetY;
                draw.drawText(rendered, cap.x + 5, ty, textColor, textShadow);
            } else {
                draw.drawCenteredText(rendered, cap.x, cap.y + barOffsetY, cap.w, cap.h, textColor, textShadow);
            }
        }

        if (tooltip != null && isHovered(mouseX, mouseY)) {
            ctx.requestTooltip(tooltip, (int) mouseX, (int) mouseY);
        }
    }

    @Override
    public boolean mouseDown(UiContext ctx, double mouseX, double mouseY, int button, int mods) {
        if (!visible || !enabled || button != 0 || !bounds.contains(mouseX, mouseY)) {
            return false;
        }
        pointerPressed = true;
        ctx.setFocused(this);
        return true;
    }

    @Override
    public boolean mouseUp(UiContext ctx, double mouseX, double mouseY, int button, int mods) {
        if (!pointerPressed || button != 0) {
            return false;
        }
        pointerPressed = false;
        if (visible && enabled && bounds.contains(mouseX, mouseY)) {
            ctx.playSound(UiSound.CLICK);
            if (onClick != null) {
                onClick.run();
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean keyDown(UiContext ctx, int keyCode, int mods) {
        if (focused && enabled && (KeyCodes.isEnter(keyCode) || keyCode == KeyCodes.SPACE)) {
            ctx.playSound(UiSound.CLICK);
            if (onClick != null) {
                onClick.run();
            }
            return true;
        }
        return false;
    }
}
