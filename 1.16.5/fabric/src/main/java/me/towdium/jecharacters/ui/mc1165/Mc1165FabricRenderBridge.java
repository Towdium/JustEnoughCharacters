package me.towdium.jecharacters.ui.mc1165;

import com.google.auto.service.AutoService;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.math.Matrix4f;
import me.towdium.jecharacters.ui.core.Rect;
import me.towdium.jecharacters.ui.render.RenderBatcher;
import me.towdium.jecharacters.ui.render.RgbaImage;
import me.towdium.jecharacters.ui.spi.UiRenderBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * Minecraft 1.16.5 Fabric SPI implementation of {@link UiRenderBridge}.
 */
@AutoService(UiRenderBridge.class)
public final class Mc1165FabricRenderBridge implements UiRenderBridge {

    private static final int GL_QUADS = 7;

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
        return new Mc1165AtlasHandle(location, texture, w, h);
    }

    @Override
    public void destroyAtlas(AtlasHandle handle) {
        if (handle instanceof Mc1165AtlasHandle) {
            Mc1165AtlasHandle mcHandle = (Mc1165AtlasHandle) handle;
            if (mcHandle.valid) {
                mcHandle.valid = false;
                Minecraft.getInstance().getTextureManager().release(mcHandle.location);
                mcHandle.texture.close();
            }
        }
    }

    public static final class FrameContext {
        public final PoseStack poseStack;
        public final float renderScale;

        public FrameContext(PoseStack poseStack, float renderScale) {
            this.poseStack = poseStack;
            this.renderScale = renderScale;
        }
    }

    @Override
    public void submitFrame(Object context, AtlasHandle atlas, RenderBatcher.CompiledFrame frame) {
        PoseStack poseStack;
        float renderScale;
        if (context instanceof FrameContext) {
            FrameContext fc = (FrameContext) context;
            poseStack = fc.poseStack;
            renderScale = fc.renderScale;
        } else if (context instanceof PoseStack) {
            poseStack = (PoseStack) context;
            renderScale = 1.0f;
        } else {
            return;
        }
        if (!(atlas instanceof Mc1165AtlasHandle)) {
            return;
        }
        Mc1165AtlasHandle mcAtlas = (Mc1165AtlasHandle) atlas;
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        Window window = mc.getWindow();
        double totalScale = window.getGuiScale() * renderScale;
        int fbH = window.getHeight();

        Deque<int[]> scissorStack = new ArrayDeque<int[]>();
        poseStack.pushPose();
        if (Math.abs(renderScale - 1.0f) > 0.0001f) {
            poseStack.scale(renderScale, renderScale, 1.0f);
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
                drawQuadBatch(poseStack, mcAtlas.location, ((RenderBatcher.QuadBatchCommand) cmd).quads(), batchZ);
            } else if (cmd instanceof RenderBatcher.TextBatchCommand) {
                batchZ += 2f;
                drawTextBatch(poseStack, font, ((RenderBatcher.TextBatchCommand) cmd).texts(), batchZ);
            }
        }

        RenderSystem.disableScissor();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        poseStack.popPose();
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
            PoseStack poseStack,
            ResourceLocation atlasLocation,
            List<RenderBatcher.AtlasQuad> quads,
            float z
    ) {
        if (quads.isEmpty()) {
            return;
        }
        Matrix4f pose = poseStack.last().pose();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableTexture();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.color4f(1.0f, 1.0f, 1.0f, 1.0f);
        Minecraft.getInstance().getTextureManager().bind(atlasLocation);

        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        buffer.begin(GL_QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (int i = 0; i < quads.size(); i++) {
            RenderBatcher.AtlasQuad q = quads.get(i);
            putVertex(buffer, pose, q.x0, q.y1, z, q.u0, q.v1, q.cBL);
            putVertex(buffer, pose, q.x1, q.y1, z, q.u1, q.v1, q.cBR);
            putVertex(buffer, pose, q.x1, q.y0, z, q.u1, q.v0, q.cTR);
            putVertex(buffer, pose, q.x0, q.y0, z, q.u0, q.v0, q.cTL);
        }
        buffer.end();
        BufferUploader.end(buffer);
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
            PoseStack poseStack,
            Font font,
            List<RenderBatcher.TextDraw> texts,
            float z
    ) {
        poseStack.pushPose();
        poseStack.translate(0.0, 0.0, z);
        for (int i = 0; i < texts.size(); i++) {
            RenderBatcher.TextDraw td = texts.get(i);
            if (td.shadow) {
                font.drawShadow(poseStack, td.text, td.x, td.y, td.argb);
            } else {
                font.draw(poseStack, td.text, td.x, td.y, td.argb);
            }
        }
        poseStack.popPose();
    }

    private static final class Mc1165AtlasHandle implements AtlasHandle {
        final ResourceLocation location;
        final DynamicTexture texture;
        final int width;
        final int height;
        boolean valid = true;

        Mc1165AtlasHandle(ResourceLocation location, DynamicTexture texture, int width, int height) {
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
