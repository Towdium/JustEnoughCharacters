package me.towdium.jecharacters.ui.mc1211;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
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
 * Minecraft 1.21.1 SPI implementation of {@link UiRenderBridge}.
 *
 * <p>Uploads the runtime-packed RGBA atlas into one nearest-filtered {@link DynamicTexture}
 * and submits each {@link RenderBatcher.QuadBatchCommand} in a single shader/texture bind
 * and a single {@link BufferBuilder} draw call.</p>
 */
public final class Mc1211RenderBridge implements UiRenderBridge {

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
                // Convert 0xAARRGGBB -> NativeImage ABGR (0xAABBGGRR)
                int abgr = (c & 0xFF00FF00) | ((c & 0x00FF0000) >>> 16) | ((c & 0x000000FF) << 16);
                nativeImage.setPixelRGBA(x, y, abgr);
            }
        }
        DynamicTexture texture = new DynamicTexture(nativeImage);
        texture.setFilter(false, false); // Crisp nearest-neighbor OreUI pixels
        ResourceLocation location = Minecraft.getInstance().getTextureManager().register(debugName, texture);
        return new Mc1211AtlasHandle(location, texture, w, h);
    }

    @Override
    public void destroyAtlas(AtlasHandle handle) {
        if (handle instanceof Mc1211AtlasHandle) {
            Mc1211AtlasHandle mcHandle = (Mc1211AtlasHandle) handle;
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
        if (!(atlas instanceof Mc1211AtlasHandle)) {
            return;
        }
        Mc1211AtlasHandle mcAtlas = (Mc1211AtlasHandle) atlas;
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

    private void drawQuadBatch(GuiGraphics graphics, ResourceLocation atlasLocation, List<RenderBatcher.AtlasQuad> quads, float z) {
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

        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (int i = 0; i < quads.size(); i++) {
            RenderBatcher.AtlasQuad q = quads.get(i);
            buffer.addVertex(pose, q.x0, q.y1, z).setUv(q.u0, q.v1).setColor(q.cBL);
            buffer.addVertex(pose, q.x1, q.y1, z).setUv(q.u1, q.v1).setColor(q.cBR);
            buffer.addVertex(pose, q.x1, q.y0, z).setUv(q.u1, q.v0).setColor(q.cTR);
            buffer.addVertex(pose, q.x0, q.y0, z).setUv(q.u0, q.v0).setColor(q.cTL);
        }
        MeshData mesh = buffer.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
    }

    private void drawTextBatch(GuiGraphics graphics, Font font, List<RenderBatcher.TextDraw> texts, float z) {
        graphics.pose().pushPose();
        graphics.pose().translate(0f, 0f, z);
        for (int i = 0; i < texts.size(); i++) {
            RenderBatcher.TextDraw td = texts.get(i);
            graphics.drawString(font, td.text, td.x, td.y, td.argb, td.shadow);
        }
        graphics.flush();
        graphics.pose().popPose();
    }

    private static final class Mc1211AtlasHandle implements AtlasHandle {
        final ResourceLocation location;
        final DynamicTexture texture;
        final int width;
        final int height;
        boolean valid = true;

        Mc1211AtlasHandle(ResourceLocation location, DynamicTexture texture, int width, int height) {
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
