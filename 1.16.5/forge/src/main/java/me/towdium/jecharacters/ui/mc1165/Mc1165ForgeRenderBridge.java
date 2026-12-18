package me.towdium.jecharacters.ui.mc1165;

import com.google.auto.service.AutoService;
import com.mojang.blaze3d.matrix.MatrixStack;
import com.mojang.blaze3d.systems.RenderSystem;
import me.towdium.jecharacters.ui.core.Rect;
import me.towdium.jecharacters.ui.render.RenderBatcher;
import me.towdium.jecharacters.ui.render.RgbaImage;
import me.towdium.jecharacters.ui.spi.UiRenderBridge;
import net.minecraft.client.MainWindow;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldVertexBufferUploader;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.NativeImage;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.vector.Matrix4f;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * Minecraft 1.16.5 Forge SPI implementation of {@link UiRenderBridge}.
 */
@AutoService(UiRenderBridge.class)
public final class Mc1165ForgeRenderBridge implements UiRenderBridge {

    private static final int GL_QUADS = 7;

    @Override
    public AtlasHandle uploadAtlas(String debugName, RgbaImage atlasImage) {
        int w = atlasImage.width();
        int h = atlasImage.height();
        NativeImage nativeImage = new NativeImage(NativeImage.PixelFormat.RGBA, w, h, false);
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
        return new Mc1165ForgeAtlasHandle(location, texture, w, h);
    }

    @Override
    public void destroyAtlas(AtlasHandle handle) {
        if (handle instanceof Mc1165ForgeAtlasHandle) {
            Mc1165ForgeAtlasHandle mcHandle = (Mc1165ForgeAtlasHandle) handle;
            if (mcHandle.valid) {
                mcHandle.valid = false;
                Minecraft.getInstance().getTextureManager().release(mcHandle.location);
                mcHandle.texture.close();
            }
        }
    }

    public static final class FrameContext {
        public final MatrixStack matrixStack;
        public final float renderScale;

        public FrameContext(MatrixStack matrixStack, float renderScale) {
            this.matrixStack = matrixStack;
            this.renderScale = renderScale;
        }
    }

    @Override
    public void submitFrame(Object context, AtlasHandle atlas, RenderBatcher.CompiledFrame frame) {
        MatrixStack matrixStack;
        float renderScale;
        if (context instanceof FrameContext) {
            FrameContext fc = (FrameContext) context;
            matrixStack = fc.matrixStack;
            renderScale = fc.renderScale;
        } else if (context instanceof MatrixStack) {
            matrixStack = (MatrixStack) context;
            renderScale = 1.0f;
        } else {
            return;
        }
        if (!(atlas instanceof Mc1165ForgeAtlasHandle)) {
            return;
        }
        Mc1165ForgeAtlasHandle mcAtlas = (Mc1165ForgeAtlasHandle) atlas;
        Minecraft mc = Minecraft.getInstance();
        FontRenderer font = mc.font;
        MainWindow window = mc.getWindow();
        double totalScale = window.getGuiScale() * renderScale;
        int fbH = window.getHeight();

        Deque<int[]> scissorStack = new ArrayDeque<int[]>();
        matrixStack.pushPose();
        if (Math.abs(renderScale - 1.0f) > 0.0001f) {
            matrixStack.scale(renderScale, renderScale, 1.0f);
        }

        float batchZ = 0f;
        for (RenderBatcher.Command cmd : frame.commands()) {
            if (cmd instanceof RenderBatcher.PushScissorCommand) {
                Rect r = ((RenderBatcher.PushScissorCommand) cmd).rect();
                int x0 = (int) Math.floor(r.x * totalScale);
                int y0 = (int) Math.floor(r.y * totalScale);
                int x1 = (int) Math.ceil(r.right() * totalScale);
                int y1 = (int) Math.ceil(r.bottom() * totalScale);
                if (!scissorStack.isEmpty()) {
                    int[] parent = scissorStack.peek();
                    x0 = Math.max(x0, parent[0]);
                    y0 = Math.max(y0, parent[1]);
                    x1 = Math.min(x1, parent[2]);
                    y1 = Math.min(y1, parent[3]);
                }
                int[] box = new int[]{x0, y0, Math.max(x0, x1), Math.max(y0, y1)};
                scissorStack.push(box);
                applyScissor(box, fbH);
            } else if (cmd instanceof RenderBatcher.PopScissorCommand) {
                if (!scissorStack.isEmpty()) {
                    scissorStack.pop();
                }
                if (scissorStack.isEmpty()) {
                    RenderSystem.disableScissor();
                } else {
                    applyScissor(scissorStack.peek(), fbH);
                }
            } else if (cmd instanceof RenderBatcher.QuadBatchCommand) {
                batchZ += 2f;
                drawQuadBatch(matrixStack, mcAtlas.location, ((RenderBatcher.QuadBatchCommand) cmd).quads(), batchZ);
            } else if (cmd instanceof RenderBatcher.TextBatchCommand) {
                batchZ += 2f;
                drawTextBatch(matrixStack, font, ((RenderBatcher.TextBatchCommand) cmd).texts(), batchZ);
            }
        }

        RenderSystem.disableScissor();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        matrixStack.popPose();
    }

    private static void applyScissor(int[] box, int fbH) {
        int x = box[0];
        int w = Math.max(0, box[2] - box[0]);
        int h = Math.max(0, box[3] - box[1]);
        int y = Math.max(0, fbH - box[3]);
        RenderSystem.enableScissor(x, y, w, h);
    }

    @SuppressWarnings("deprecation")
    private static void drawQuadBatch(
            MatrixStack matrixStack,
            ResourceLocation atlasLocation,
            List<RenderBatcher.AtlasQuad> quads,
            float z
    ) {
        if (quads.isEmpty()) {
            return;
        }
        Matrix4f pose = matrixStack.last().pose();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableTexture();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.color4f(1.0f, 1.0f, 1.0f, 1.0f);
        Minecraft.getInstance().getTextureManager().bind(atlasLocation);

        BufferBuilder buffer = Tessellator.getInstance().getBuilder();
        buffer.begin(GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        for (int i = 0; i < quads.size(); i++) {
            RenderBatcher.AtlasQuad q = quads.get(i);
            putVertex(buffer, pose, q.x0, q.y1, z, q.u0, q.v1, q.cBL);
            putVertex(buffer, pose, q.x1, q.y1, z, q.u1, q.v1, q.cBR);
            putVertex(buffer, pose, q.x1, q.y0, z, q.u1, q.v0, q.cTR);
            putVertex(buffer, pose, q.x0, q.y0, z, q.u0, q.v0, q.cTL);
        }
        buffer.end();
        WorldVertexBufferUploader.end(buffer);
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
            MatrixStack matrixStack,
            FontRenderer font,
            List<RenderBatcher.TextDraw> texts,
            float z
    ) {
        matrixStack.pushPose();
        matrixStack.translate(0.0, 0.0, z);
        for (int i = 0; i < texts.size(); i++) {
            RenderBatcher.TextDraw td = texts.get(i);
            if (td.shadow) {
                font.drawShadow(matrixStack, td.text, td.x, td.y, td.argb);
            } else {
                font.draw(matrixStack, td.text, td.x, td.y, td.argb);
            }
        }
        matrixStack.popPose();
    }

    private static final class Mc1165ForgeAtlasHandle implements AtlasHandle {
        final ResourceLocation location;
        final DynamicTexture texture;
        final int width;
        final int height;
        boolean valid = true;

        Mc1165ForgeAtlasHandle(ResourceLocation location, DynamicTexture texture, int width, int height) {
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
