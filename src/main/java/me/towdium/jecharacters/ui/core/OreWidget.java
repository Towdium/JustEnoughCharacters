package me.towdium.jecharacters.ui.core;

import me.towdium.jecharacters.ui.render.DrawList;
import org.jetbrains.annotations.Nullable;

/**
 * Base class for all cross-version OreUI widgets.
 */
public abstract class OreWidget {

    protected Rect bounds = Rect.EMPTY;
    protected boolean visible = true;
    protected boolean enabled = true;
    protected boolean focused = false;
    @Nullable
    protected String tooltip;

    public Rect bounds() {
        return bounds;
    }

    public void setBounds(int x, int y, int w, int h) {
        this.bounds = new Rect(x, y, w, h);
    }

    public void setBounds(Rect rect) {
        this.bounds = rect;
    }

    public boolean visible() {
        return visible;
    }

    public void setVisible(boolean visible) {
        this.visible = visible;
    }

    public boolean enabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean focused() {
        return focused;
    }

    public void setFocused(boolean focused) {
        this.focused = focused;
    }

    @Nullable
    public String tooltip() {
        return tooltip;
    }

    public void setTooltip(@Nullable String tooltip) {
        this.tooltip = tooltip;
    }

    public boolean isHovered(double mouseX, double mouseY) {
        return visible && bounds.contains(mouseX, mouseY);
    }

    public void tick(UiContext ctx, float dtSeconds) {
    }

    public abstract void render(UiContext ctx, DrawList draw, double mouseX, double mouseY);

    public boolean mouseDown(UiContext ctx, double mouseX, double mouseY, int button, int mods) {
        return false;
    }

    public boolean mouseUp(UiContext ctx, double mouseX, double mouseY, int button, int mods) {
        return false;
    }

    public boolean mouseDrag(UiContext ctx, double mouseX, double mouseY, int button, double dx, double dy) {
        return false;
    }

    public boolean mouseScroll(UiContext ctx, double mouseX, double mouseY, double deltaY) {
        return false;
    }

    public boolean keyDown(UiContext ctx, int keyCode, int mods) {
        return false;
    }

    public boolean charTyped(UiContext ctx, char chr, int mods) {
        return false;
    }
}
