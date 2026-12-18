package me.towdium.jecharacters.ui.render;

import me.towdium.jecharacters.ui.core.Rect;
import me.towdium.jecharacters.ui.spi.UiFontBridge;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * High-level immediate-style drawing API backed by {@link RenderBatcher} and {@link RuntimeSpriteAtlas}.
 * Every primitive (solid rect, border, bevel, pixel icon) emits batched {@code AtlasQuad}s sharing
 * the single runtime-packed atlas texture.
 */
public final class DrawList {

    private final RuntimeSpriteAtlas atlas;
    private final UiFontBridge font;
    private final RenderBatcher batcher = new RenderBatcher();
    private final Deque<RenderLayer> layerStack = new ArrayDeque<RenderLayer>();
    private final Deque<Rect> scissorStack = new ArrayDeque<Rect>();

    public DrawList(RuntimeSpriteAtlas atlas, UiFontBridge font) {
        this.atlas = atlas;
        this.font = font;
        layerStack.push(RenderLayer.SURFACE);
    }

    public void reset() {
        batcher.clear();
        layerStack.clear();
        scissorStack.clear();
        layerStack.push(RenderLayer.SURFACE);
    }

    public UiFontBridge font() {
        return font;
    }

    public RuntimeSpriteAtlas atlas() {
        return atlas;
    }

    public void pushLayer(RenderLayer layer) {
        layerStack.push(layer);
    }

    public void popLayer() {
        if (layerStack.size() > 1) {
            layerStack.pop();
        }
    }

    public RenderLayer currentLayer() {
        return layerStack.peek();
    }

    public void pushScissor(Rect rect) {
        Rect current = scissorStack.peek();
        Rect effective = current == null ? rect : current.intersect(rect);
        scissorStack.push(effective);
    }

    public void pushScissor(int x, int y, int w, int h) {
        pushScissor(new Rect(x, y, w, h));
    }

    public void popScissor() {
        if (!scissorStack.isEmpty()) {
            scissorStack.pop();
        }
    }

    @Nullable
    public Rect currentScissor() {
        return scissorStack.peek();
    }

    public void fillRect(float x, float y, float w, float h, int argb) {
        if (w <= 0 || h <= 0 || (argb >>> 24) == 0) {
            return;
        }
        SpriteRegion white = atlas.whiteRegion();
        batcher.emitQuad(
                currentLayer(), currentScissor(),
                x, y, x + w, y + h,
                white.u0(), white.v0(), white.u1(), white.v1(),
                argb, argb, argb, argb
        );
    }

    public void fillRect(Rect r, int argb) {
        fillRect(r.x, r.y, r.w, r.h, argb);
    }

    public void fillVerticalGradient(float x, float y, float w, float h, int topArgb, int bottomArgb) {
        if (w <= 0 || h <= 0) {
            return;
        }
        SpriteRegion white = atlas.whiteRegion();
        batcher.emitQuad(
                currentLayer(), currentScissor(),
                x, y, x + w, y + h,
                white.u0(), white.v0(), white.u1(), white.v1(),
                topArgb, bottomArgb, bottomArgb, topArgb
        );
    }

    /**
     * Draws a crisp pixel outer frame (4 non-overlapping edge rects) with 0px border-radius.
     */
    public void drawBorder(float x, float y, float w, float h, float thickness, int argb) {
        if (w <= 0 || h <= 0 || thickness <= 0 || (argb >>> 24) == 0) {
            return;
        }
        float t = Math.min(thickness, Math.min(w * 0.5f, h * 0.5f));
        fillRect(x, y, w, t, argb); // top
        fillRect(x, y + h - t, w, t, argb); // bottom
        fillRect(x, y + t, t, h - t * 2f, argb); // left
        fillRect(x + w - t, y + t, t, h - t * 2f, argb); // right
    }

    /**
     * Draws an OreUI top/left highlight + bottom/right shadow inner bevel.
     */
    public void drawBevel(float x, float y, float w, float h, float thickness, int topLeftArgb, int bottomRightArgb) {
        if (w <= 0 || h <= 0 || thickness <= 0) {
            return;
        }
        fillRect(x, y, w, thickness, topLeftArgb); // top
        fillRect(x, y + thickness, thickness, Math.max(0, h - thickness), topLeftArgb); // left
        fillRect(x + thickness, y + h - thickness, Math.max(0, w - thickness), thickness, bottomRightArgb); // bottom
        fillRect(x + w - thickness, y + thickness, thickness, Math.max(0, h - thickness * 2f), bottomRightArgb); // right
    }

    /**
     * Draws an OreWidget-compliant centered bottom short accent bar (height 2px, width 16..44px).
     */
    public void drawBottomShortBarCentered(float boxX, float boxY, float boxW, float boxH, float insetBottom, int argb) {
        float barW = Math.max(14f, Math.min(36f, Math.round(boxW * 0.30f)));
        if (barW > boxW - 8f) {
            barW = Math.max(8f, boxW - 8f);
        }
        float barX = boxX + Math.round((boxW - barW) * 0.5f);
        float barY = boxY + boxH - insetBottom - 1f;
        fillRect(barX, barY, barW, 1.5f, argb);
    }

    /**
     * Draws an OreWidget-compliant table selected-row bottom short bar (left: +12px, width: 24px, height: 2px).
     */
    public void drawTableRowBottomBar(float rowX, float rowY, float rowH, int argb) {
        fillRect(rowX + 12f, rowY + rowH - 2f, 24f, 2f, argb);
    }

    public void drawSprite(SpriteId id, float x, float y, float w, float h) {
        drawSprite(id, x, y, w, h, 0xFFFFFFFF);
    }

    public void drawSprite(SpriteId id, float x, float y, float w, float h, int tintArgb) {
        if (w <= 0 || h <= 0 || (tintArgb >>> 24) == 0) {
            return;
        }
        SpriteRegion r = atlas.region(id);
        batcher.emitQuad(
                currentLayer(), currentScissor(),
                x, y, x + w, y + h,
                r.u0(), r.v0(), r.u1(), r.v1(),
                tintArgb, tintArgb, tintArgb, tintArgb
        );
    }

    /**
     * Draws a sprite at its exact native pixel dimensions (1:1 crisp pixel rendering, zero downscale distortion).
     */
    public void drawSpriteNative(SpriteId id, float x, float y, int tintArgb) {
        SpriteRegion r = atlas.region(id);
        drawSprite(id, Math.round(x), Math.round(y), r.width(), r.height(), tintArgb);
    }

    public void drawSpriteNativeCentered(SpriteId id, Rect box, int tintArgb) {
        SpriteRegion r = atlas.region(id);
        int sx = box.x + (box.w - r.width()) / 2;
        int sy = box.y + (box.h - r.height()) / 2;
        drawSprite(id, sx, sy, r.width(), r.height(), tintArgb);
    }

    public SpriteRegion spriteRegion(SpriteId id) {
        return atlas.region(id);
    }

    public void drawText(String text, int x, int y, int argb, boolean shadow) {
        batcher.emitText(currentLayer(), currentScissor(), x, y, text, argb, shadow);
    }

    public void drawCenteredText(String text, float boxX, float boxY, float boxW, float boxH, int argb, boolean shadow) {
        if (text == null || text.isEmpty()) {
            return;
        }
        int tw = font.measureWidth(text);
        int th = font.lineHeight();
        int tx = Math.round(boxX + (boxW - tw) * 0.5f);
        int ty = Math.round(boxY + (boxH - th) * 0.5f);
        drawText(text, tx, ty, argb, shadow);
    }

    public void drawTrimmedText(String text, int x, int y, int maxWidth, int argb, boolean shadow) {
        String trimmed = font.trimToWidth(text, maxWidth);
        drawText(trimmed, x, y, argb, shadow);
    }

    public RenderBatcher.CompiledFrame compile() {
        return batcher.compile();
    }
}
