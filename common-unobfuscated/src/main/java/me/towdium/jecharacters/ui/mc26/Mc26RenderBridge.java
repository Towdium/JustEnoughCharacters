package me.towdium.jecharacters.ui.mc26;

import com.google.auto.service.AutoService;
import com.mojang.blaze3d.platform.NativeImage;
import me.towdium.jecharacters.ui.core.Rect;
import me.towdium.jecharacters.ui.render.RenderBatcher;
import me.towdium.jecharacters.ui.render.RgbaImage;
import me.towdium.jecharacters.ui.spi.UiRenderBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Minecraft 26.x SPI implementation of {@link UiRenderBridge} using {@link GuiGraphicsExtractor}.
 */
@AutoService(UiRenderBridge.class)
public final class Mc26RenderBridge implements UiRenderBridge {

    private static final AtomicInteger ATLAS_COUNTER = new AtomicInteger();

    @Override
    public AtlasHandle uploadAtlas(String debugName, RgbaImage atlasImage) {
        int w = atlasImage.width();
        int h = atlasImage.height();
        NativeImage nativeImage = new NativeImage(NativeImage.Format.RGBA, w, h, false);
        int[] argb = atlasImage.rawPixels();
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                nativeImage.setPixel(x, y, argb[row + x]);
            }
        }
        String sanitized = debugName == null ? "atlas" : debugName.replaceAll("[^a-z0-9_.-]", "_");
        Identifier id = Identifier.fromNamespaceAndPath(
                "jecharacters",
                "dynamic/" + sanitized + "_" + ATLAS_COUNTER.incrementAndGet()
        );
        DynamicTexture texture = new DynamicTexture(() -> "jecharacters_" + sanitized, nativeImage);
        Minecraft.getInstance().getTextureManager().register(id, texture);
        return new Mc26AtlasHandle(id, texture, w, h);
    }

    @Override
    public void destroyAtlas(AtlasHandle handle) {
        if (handle instanceof Mc26AtlasHandle mcHandle && mcHandle.valid) {
            mcHandle.valid = false;
            Minecraft.getInstance().getTextureManager().release(mcHandle.id);
        }
    }

    public static final class FrameContext {
        public final GuiGraphicsExtractor graphics;
        public final float renderScale;

        public FrameContext(GuiGraphicsExtractor graphics, float renderScale) {
            this.graphics = graphics;
            this.renderScale = renderScale;
        }
    }

    @Override
    public void submitFrame(Object context, AtlasHandle atlas, RenderBatcher.CompiledFrame frame) {
        GuiGraphicsExtractor graphics;
        float renderScale;
        if (context instanceof FrameContext fc) {
            graphics = fc.graphics;
            renderScale = fc.renderScale;
        } else if (context instanceof GuiGraphicsExtractor g) {
            graphics = g;
            renderScale = 1.0f;
        } else {
            return;
        }
        if (!(atlas instanceof Mc26AtlasHandle mcAtlas)) {
            return;
        }
        Font font = Minecraft.getInstance().font;

        graphics.pose().pushMatrix();
        if (Math.abs(renderScale - 1.0f) > 0.0001f) {
            graphics.pose().scale(renderScale, renderScale);
        }

        for (RenderBatcher.Command cmd : frame.commands()) {
            if (cmd instanceof RenderBatcher.PushScissorCommand push) {
                Rect r = push.rect();
                graphics.enableScissor(r.x, r.y, r.right(), r.bottom());
            } else if (cmd instanceof RenderBatcher.PopScissorCommand) {
                graphics.disableScissor();
            } else if (cmd instanceof RenderBatcher.QuadBatchCommand qb) {
                graphics.nextStratum();
                drawQuadBatch(graphics, mcAtlas, qb.quads());
            } else if (cmd instanceof RenderBatcher.TextBatchCommand tb) {
                graphics.nextStratum();
                drawTextBatch(graphics, font, tb.texts());
            }
        }

        graphics.pose().popMatrix();
    }

    private static void drawQuadBatch(
            GuiGraphicsExtractor graphics,
            Mc26AtlasHandle atlas,
            List<RenderBatcher.AtlasQuad> quads
    ) {
        int texW = atlas.width;
        int texH = atlas.height;
        for (int i = 0; i < quads.size(); i++) {
            RenderBatcher.AtlasQuad q = quads.get(i);
            int x = Math.round(q.x0);
            int y = Math.round(q.y0);
            int w = Math.round(q.x1) - x;
            int h = Math.round(q.y1) - y;
            if (w <= 0 || h <= 0) {
                continue;
            }
            float u = q.u0 * texW;
            float v = q.v0 * texH;
            int uW = Math.max(1, Math.round((q.u1 - q.u0) * texW));
            int vH = Math.max(1, Math.round((q.v1 - q.v0) * texH));
            graphics.blit(
                    RenderPipelines.GUI_TEXTURED,
                    atlas.id,
                    x, y,
                    u, v,
                    w, h,
                    uW, vH,
                    texW, texH,
                    q.cTL
            );
        }
    }

    private static void drawTextBatch(
            GuiGraphicsExtractor graphics,
            Font font,
            List<RenderBatcher.TextDraw> texts
    ) {
        for (int i = 0; i < texts.size(); i++) {
            RenderBatcher.TextDraw td = texts.get(i);
            graphics.text(font, td.text, td.x, td.y, td.argb, td.shadow);
        }
    }

    private static final class Mc26AtlasHandle implements AtlasHandle {
        final Identifier id;
        final DynamicTexture texture;
        final int width;
        final int height;
        boolean valid = true;

        Mc26AtlasHandle(Identifier id, DynamicTexture texture, int width, int height) {
            this.id = id;
            this.texture = texture;
            this.width = width;
            this.height = height;
        }

        @Override
        public int width() {
            return width;
        }

        @Override
        public int height() {
            return height;
        }

        @Override
        public boolean isValid() {
            return valid;
        }
    }
}
