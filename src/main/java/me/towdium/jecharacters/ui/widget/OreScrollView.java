package me.towdium.jecharacters.ui.widget;

import me.towdium.jecharacters.ui.core.OreWidget;
import me.towdium.jecharacters.ui.core.Rect;
import me.towdium.jecharacters.ui.core.UiContext;
import me.towdium.jecharacters.ui.render.DrawList;
import me.towdium.jecharacters.ui.theme.OreMotion;
import me.towdium.jecharacters.ui.theme.OreTheme;

/**
 * L1/L2 Scrollable container helper with smooth wheel inertia, scissor clipping, and OreUI pixel scrollbar.
 */
public final class OreScrollView {

    public static final int SCROLLBAR_WIDTH = 6;

    private Rect viewport = Rect.EMPTY;
    private int contentHeight = 0;
    private float scrollY = 0f;
    private float targetScrollY = 0f;
    private boolean draggingThumb = false;
    private double dragStartMouseY = 0;
    private float dragStartScrollY = 0f;

    public void setViewport(Rect viewport, int contentHeight) {
        this.viewport = viewport;
        this.contentHeight = Math.max(0, contentHeight);
        clampTargets();
    }

    public Rect viewport() {
        return viewport;
    }

    public int scrollOffsetInt() {
        return Math.round(scrollY);
    }

    public int maxScroll() {
        return Math.max(0, contentHeight - viewport.h);
    }

    public boolean needsScrollbar() {
        return maxScroll() > 0;
    }

    public int contentWidth() {
        return needsScrollbar() ? Math.max(0, viewport.w - SCROLLBAR_WIDTH - 4) : viewport.w;
    }

    public void scrollToTop() {
        targetScrollY = 0f;
        scrollY = 0f;
    }

    public void tick(float dtSeconds, boolean reducedMotion) {
        clampTargets();
        scrollY = OreMotion.approach(scrollY, targetScrollY, dtSeconds, 22f, reducedMotion);
    }

    public boolean mouseScroll(double mouseX, double mouseY, double deltaY) {
        if (!viewport.contains(mouseX, mouseY) || !needsScrollbar()) {
            return false;
        }
        targetScrollY -= (float) (deltaY * 28.0);
        clampTargets();
        return true;
    }

    public boolean mouseDown(double mouseX, double mouseY, int button) {
        if (button != 0 || !needsScrollbar()) {
            return false;
        }
        Rect track = scrollbarTrackRect();
        if (!track.contains(mouseX, mouseY)) {
            return false;
        }
        Rect thumb = scrollbarThumbRect(track);
        if (thumb.contains(mouseX, mouseY)) {
            draggingThumb = true;
            dragStartMouseY = mouseY;
            dragStartScrollY = targetScrollY;
            return true;
        }
        // Jump to clicked track position
        float ratio = (float) ((mouseY - track.y - thumb.h * 0.5) / Math.max(1, track.h - thumb.h));
        targetScrollY = OreMotion.clamp01(ratio) * maxScroll();
        clampTargets();
        return true;
    }

    public boolean mouseDrag(double mouseY, int button) {
        if (!draggingThumb || button != 0) {
            return false;
        }
        Rect track = scrollbarTrackRect();
        Rect thumb = scrollbarThumbRect(track);
        int travel = Math.max(1, track.h - thumb.h);
        float delta = (float) ((mouseY - dragStartMouseY) / travel) * maxScroll();
        targetScrollY = dragStartScrollY + delta;
        clampTargets();
        scrollY = targetScrollY;
        return true;
    }

    public void mouseUp() {
        draggingThumb = false;
    }

    public void renderScrollbar(UiContext ctx, DrawList draw, double mouseX, double mouseY) {
        if (!needsScrollbar()) {
            return;
        }
        OreTheme t = ctx.theme();
        Rect track = scrollbarTrackRect();
        Rect thumb = scrollbarThumbRect(track);

        draw.fillRect(track, t.bgInset);
        draw.drawBorder(track.x, track.y, track.w, track.h, 1f, t.ctrlBorder);

        boolean hov = draggingThumb || thumb.contains(mouseX, mouseY);
        int face = hov ? t.thumbFaceHover : t.thumbFace;
        int rim = hov ? t.thumbRimHover : t.thumbRim;
        draw.fillRect(thumb, t.ctrlBorder);
        if (thumb.w > 2 && thumb.h > 2) {
            draw.fillRect(thumb.x + 1, thumb.y + 1, thumb.w - 2, thumb.h - 2, face);
            draw.fillRect(thumb.x + 1, thumb.y + 1, thumb.w - 2, 1f, rim);
        }
    }

    private Rect scrollbarTrackRect() {
        return new Rect(viewport.right() - SCROLLBAR_WIDTH, viewport.y + 2, SCROLLBAR_WIDTH, Math.max(0, viewport.h - 4));
    }

    private Rect scrollbarThumbRect(Rect track) {
        int maxS = maxScroll();
        if (maxS <= 0 || track.h <= 0) {
            return track;
        }
        float visibleRatio = (float) viewport.h / (float) Math.max(1, contentHeight);
        int thumbH = Math.max(20, Math.min(track.h, Math.round(track.h * visibleRatio)));
        float scrollRatio = scrollY / (float) maxS;
        int thumbY = track.y + Math.round((track.h - thumbH) * OreMotion.clamp01(scrollRatio));
        return new Rect(track.x, thumbY, track.w, thumbH);
    }

    private void clampTargets() {
        int maxS = maxScroll();
        if (targetScrollY < 0f) targetScrollY = 0f;
        if (targetScrollY > maxS) targetScrollY = maxS;
        if (scrollY < 0f) scrollY = 0f;
        if (scrollY > maxS) scrollY = maxS;
    }

    public static void dispatchToChild(OreWidget child, UiContext ctx, DrawList draw, double mouseX, double mouseY, Rect clip) {
        if (!child.visible()) {
            return;
        }
        if (child.bounds().bottom() < clip.y || child.bounds().y > clip.bottom()) {
            return;
        }
        child.render(ctx, draw, mouseX, mouseY);
    }
}
