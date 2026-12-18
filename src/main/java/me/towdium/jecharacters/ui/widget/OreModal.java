package me.towdium.jecharacters.ui.widget;

import me.towdium.jecharacters.ui.core.KeyCodes;
import me.towdium.jecharacters.ui.core.OreWidget;
import me.towdium.jecharacters.ui.core.Rect;
import me.towdium.jecharacters.ui.core.UiContext;
import me.towdium.jecharacters.ui.render.DrawList;
import me.towdium.jecharacters.ui.render.RenderLayer;
import me.towdium.jecharacters.ui.render.SpriteId;
import me.towdium.jecharacters.ui.theme.OreTheme;

import java.util.ArrayList;
import java.util.List;

/**
 * L3 Overlay: Centered OreUI Modal Dialog rendered on {@link RenderLayer#MODAL}.
 */
public abstract class OreModal {

    protected final String title;
    protected final int preferredWidth;
    protected final int preferredHeight;
    protected Rect dialogBounds = Rect.EMPTY;
    protected Rect bodyBounds = Rect.EMPTY;
    protected final List<OreWidget> children = new ArrayList<OreWidget>();
    private final OreButton closeButton;

    protected OreModal(String title, int preferredWidth, int preferredHeight) {
        this.title = title;
        this.preferredWidth = preferredWidth;
        this.preferredHeight = preferredHeight;
        this.closeButton = new OreButton("", null).icon(SpriteId.ICON_CLOSE).iconSize(10).lip(OreBrick.LipSize.NONE);
    }

    public void layout(int viewportW, int viewportH) {
        int w = Math.min(preferredWidth, Math.max(220, viewportW - 32));
        int h = Math.min(preferredHeight, Math.max(150, viewportH - 32));
        int x = (viewportW - w) / 2;
        int y = (viewportH - h) / 2;
        dialogBounds = new Rect(x, y, w, h);
        bodyBounds = new Rect(x + 10, y + 28, w - 20, h - 62);
        closeButton.setBounds(x + w - 20, y + 4, 16, 16);
        layoutContent(dialogBounds, bodyBounds);
    }

    protected abstract void layoutContent(Rect dialog, Rect body);

    protected void renderBody(UiContext ctx, DrawList draw, double mouseX, double mouseY) {
    }

    public void tick(UiContext ctx, float dtSeconds) {
        closeButton.setOnClick(ctx::closeModal);
        closeButton.tick(ctx, dtSeconds);
        for (OreWidget child : children) {
            child.tick(ctx, dtSeconds);
        }
    }

    public void render(UiContext ctx, DrawList draw, double mouseX, double mouseY) {
        OreTheme t = ctx.theme();
        draw.pushLayer(RenderLayer.MODAL);

        // Backdrop scrim
        draw.fillRect(0, 0, ctx.viewportWidth(), ctx.viewportHeight(), t.bgBackdrop);

        // Dialog frame
        OreSurface.draw(draw, t, dialogBounds, OreSurface.Variant.PANEL);

        // Header strip inside surface (1px crisp frame)
        Rect header = new Rect(dialogBounds.x, dialogBounds.y, dialogBounds.w, 24);
        draw.fillRect(header, t.bgHeader);
        draw.drawBorder(header.x, header.y, header.w, header.h, 1f, t.outerFrame);
        draw.drawTrimmedText(title, header.x + 8, header.y + (header.h - draw.font().lineHeight()) / 2 + 1, header.w - 32, t.ink, false);
        closeButton.render(ctx, draw, mouseX, mouseY);

        // Footer strip
        Rect footer = new Rect(dialogBounds.x, dialogBounds.bottom() - 28, dialogBounds.w, 28);
        draw.fillRect(footer, t.bgFooter);
        draw.drawBorder(footer.x, footer.y, footer.w, footer.h, 1f, t.outerFrame);

        renderBody(ctx, draw, mouseX, mouseY);
        for (OreWidget child : children) {
            child.render(ctx, draw, mouseX, mouseY);
        }

        draw.popLayer();
    }

    public boolean mouseDown(UiContext ctx, double mouseX, double mouseY, int button, int mods) {
        if (closeButton.mouseDown(ctx, mouseX, mouseY, button, mods)) {
            return true;
        }
        for (int i = children.size() - 1; i >= 0; i--) {
            if (children.get(i).mouseDown(ctx, mouseX, mouseY, button, mods)) {
                return true;
            }
        }
        if (!dialogBounds.contains(mouseX, mouseY)) {
            ctx.closeModal();
        }
        return true;
    }

    public boolean mouseUp(UiContext ctx, double mouseX, double mouseY, int button, int mods) {
        if (closeButton.mouseUp(ctx, mouseX, mouseY, button, mods)) {
            return true;
        }
        for (int i = children.size() - 1; i >= 0; i--) {
            if (children.get(i).mouseUp(ctx, mouseX, mouseY, button, mods)) {
                return true;
            }
        }
        return true;
    }

    public boolean keyDown(UiContext ctx, int keyCode, int mods) {
        if (keyCode == KeyCodes.ESCAPE) {
            ctx.closeModal();
            return true;
        }
        OreWidget focused = ctx.focusedWidget();
        if (focused != null && children.contains(focused)) {
            return focused.keyDown(ctx, keyCode, mods);
        }
        return true;
    }

    public boolean charTyped(UiContext ctx, char chr, int mods) {
        OreWidget focused = ctx.focusedWidget();
        if (focused != null && children.contains(focused)) {
            return focused.charTyped(ctx, chr, mods);
        }
        return true;
    }
}
