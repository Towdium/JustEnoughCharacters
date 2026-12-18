package me.towdium.jecharacters.ui.mc1201;

import com.google.auto.service.AutoService;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import me.towdium.jecharacters.ui.core.Rect;
import me.towdium.jecharacters.ui.render.RenderBatcher;
import me.towdium.jecharacters.ui.render.RgbaImage;
import me.towdium.jecharacters.ui.spi.UiRenderBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Minecraft 1.20.1 SPI implementation of {@link UiRenderBridge}.
 */
@AutoService(UiRenderBridge.class)
public final class Mc1201RenderBridge implements UiRenderBridge {

    @Override
    public AtlasHandle uploadAtlas(String debugName, RgbaImage atlasImage) {
        int w = atlasImage.width();
        int h = atlasImage.height();
        NativeImage nativeImage = new NativeImage(NativeImage.Format.RGBA, w, h, false);
        int[] argb = atlasImage.rawPixels();
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int c = argb[row + x];
                int abgr = (c & 0xFF00FF00) | ((c & 0x00FF0000) >>> 16) | ((c & 0x000000FF) << 16);
                nativeImage.setPixelRGBA(x, y, abgr);
            }
        }
        DynamicTexture texture = new DynamicTexture(nativeImage);
        texture.setFilter(false, false);
        ResourceLocation location = Minecraft.getInstance().getTextureManager().register(debugName, texture);
        return new Mc1201AtlasHandle(location, texture, w, h);
    }

    @Override
    public void destroyAtlas(AtlasHandle handle) {
        if (handle instanceof Mc1201AtlasHandle) {
            Mc1201AtlasHandle mcHandle = (Mc1201AtlasHandle) handle;
            if (mcHandle.valid) {
                mcHandle.valid = false;
                Minecraft.getInstance().getTextureManager().release(mcHandle.location);
                mcHandle.texture.close();
            }
        }
    }

    public static final class FrameContext {
        public final GuiGraphics graphics;
        public final float renderScale;

        public FrameContext(GuiGraphics graphics, float renderScale) {
            this.graphics = graphics;
            this.renderScale = renderScale;
        }
    }

    @Override
    public void submitFrame(Object context, AtlasHandle atlas, RenderBatcher.CompiledFrame frame) {
        GuiGraphics graphics;
        float renderScale;
        if (context instanceof FrameContext) {
            FrameContext fc = (FrameContext) context;
            graphics = fc.graphics;
            renderScale = fc.renderScale;
        } else if (context instanceof GuiGraphics) {
            graphics = (GuiGraphics) context;
            renderScale = 1.0f;
        } else {
            return;
        }
        if (!(atlas instanceof Mc1201AtlasHandle)) {
            return;
        }
        Mc1201AtlasHandle mcAtlas = (Mc1201AtlasHandle) atlas;
        Font font = Minecraft.getInstance().font;

        graphics.flush();
        graphics.pose().pushPose();
        if (Math.abs(renderScale - 1.0f) > 0.0001f) {
            graphics.pose().scale(renderScale, renderScale, 1.0f);
        }

        float batchZ = 0f;
        for (RenderBatcher.Command cmd : frame.commands()) {
            if (cmd instanceof RenderBatcher.PushScissorCommand) {
                Rect r = ((RenderBatcher.PushScissorCommand) cmd).rect();
                int sx0 = (int) Math.floor(r.x * renderScale);
                int sy0 = (int) Math.floor(r.y * renderScale);
                int sx1 = (int) Math.ceil(r.right() * renderScale);
                int sy1 = (int) Math.ceil(r.bottom() * renderScale);
                graphics.enableScissor(sx0, sy0, sx1, sy1);
            } else if (cmd instanceof RenderBatcher.PopScissorCommand) {
                graphics.disableScissor();
            } else if (cmd instanceof RenderBatcher.QuadBatchCommand) {
                batchZ += 2f;
                drawQuadBatch(graphics, mcAtlas.location, ((RenderBatcher.QuadBatchCommand) cmd).quads(), batchZ);
            } else if (cmd instanceof RenderBatcher.TextBatchCommand) {
                batchZ += 2f;
                drawTextBatch(graphics, font, ((RenderBatcher.TextBatchCommand) cmd).texts(), batchZ);
            }
        }

        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        graphics.pose().popPose();
    }

    private static void drawQuadBatch(
            GuiGraphics graphics,
            ResourceLocation atlasLocation,
            List<RenderBatcher.AtlasQuad> quads,
            float z
    ) {
        if (quads.isEmpty()) {
            return;
        }
        Matrix4f pose = graphics.pose().last().pose();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, atlasLocation);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (int i = 0; i < quads.size(); i++) {
            RenderBatcher.AtlasQuad q = quads.get(i);
            putVertex(buffer, pose, q.x0, q.y1, z, q.u0, q.v1, q.cBL);
            putVertex(buffer, pose, q.x1, q.y1, z, q.u1, q.v1, q.cBR);
            putVertex(buffer, pose, q.x1, q.y0, z, q.u1, q.v0, q.cTR);
            putVertex(buffer, pose, q.x0, q.y0, z, q.u0, q.v0, q.cTL);
        }
        BufferUploader.drawWithShader(buffer.end());
    }

    private static void putVertex(
            BufferBuilder buffer,
            Matrix4f pose,
            float x,
            float y,
            float z,
            float u,
            float v,
            int argb
    ) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        buffer.vertex(pose, x, y, z).uv(u, v).color(r, g, b, a).endVertex();
    }

    private static void drawTextBatch(
            GuiGraphics graphics,
            Font font,
            List<RenderBatcher.TextDraw> texts,
            float z
    ) {
        graphics.pose().pushPose();
        graphics.pose().translate(0f, 0f, z);
        for (int i = 0; i < texts.size(); i++) {
            RenderBatcher.TextDraw td = texts.get(i);
            graphics.drawString(font, td.text, td.x, td.y, td.argb, td.shadow);
        }
        graphics.flush();
        graphics.pose().popPose();
    }

    private static final class Mc1201AtlasHandle implements AtlasHandle {
        final ResourceLocation location;
        final DynamicTexture texture;
        final int width;
        final int height;
        boolean valid = true;

        Mc1201AtlasHandle(ResourceLocation location, DynamicTexture texture, int width, int height) {
            this.location = location;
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
