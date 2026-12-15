package dev.vfyjxf.jechcompat.runtime.mixin;

import com.mojang.blaze3d.matrix.MatrixStack;
import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.minecraft.client.renderer.IRenderTypeBuffer;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.client.renderer.model.IBakedModel;
import net.minecraft.client.renderer.model.ItemCameraTransforms;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.vector.Vector4f;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Captures GUI-rendered ItemStacks in MC 1.16.5 Forge (both standard renderGuiItem and batched TransformType.GUI renders). */
@Mixin(ItemRenderer.class)
public abstract class ItemRendererCaptureMixin {

    @Unique
    private static final float[] jechcompat$MODELVIEW = new float[16];

    @Unique
    private boolean jechcompat$inRenderGuiItem;

    @Inject(
            method = "renderGuiItem(Lnet/minecraft/item/ItemStack;IILnet/minecraft/client/renderer/model/IBakedModel;)V",
            at = @At("HEAD")
    )
    private void jechcompatCaptureGuiItem(ItemStack itemStack, int x, int y, IBakedModel model, CallbackInfo ci) {
        this.jechcompat$inRenderGuiItem = true;
        if (!RenderedUiCapture.isEnabled() || itemStack == null || itemStack.isEmpty()) return;
        GL11.glGetFloatv(GL11.GL_MODELVIEW_MATRIX, jechcompat$MODELVIEW);
        float sx = x + 8.0f + jechcompat$MODELVIEW[12];
        float sy = y + 8.0f + jechcompat$MODELVIEW[13];
        RenderedUiCapture.recordItem(itemStack, sx, sy);
    }

    @Inject(
            method = "renderGuiItem(Lnet/minecraft/item/ItemStack;IILnet/minecraft/client/renderer/model/IBakedModel;)V",
            at = @At("RETURN")
    )
    private void jechcompatEndGuiItem(ItemStack itemStack, int x, int y, IBakedModel model, CallbackInfo ci) {
        this.jechcompat$inRenderGuiItem = false;
    }

    @Inject(
            method = "render(Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/renderer/model/ItemCameraTransforms$TransformType;ZLcom/mojang/blaze3d/matrix/MatrixStack;Lnet/minecraft/client/renderer/IRenderTypeBuffer;IILnet/minecraft/client/renderer/model/IBakedModel;)V",
            at = @At("HEAD")
    )
    private void jechcompatCaptureBatchedGuiItem(
            ItemStack itemStack,
            ItemCameraTransforms.TransformType transformType,
            boolean leftHand,
            MatrixStack poseStack,
            IRenderTypeBuffer buffer,
            int combinedLight,
            int combinedOverlay,
            IBakedModel model,
            CallbackInfo ci
    ) {
        if (this.jechcompat$inRenderGuiItem
                || transformType != ItemCameraTransforms.TransformType.GUI
                || !RenderedUiCapture.isEnabled()
                || itemStack == null
                || itemStack.isEmpty()) {
            return;
        }
        Vector4f pos = new Vector4f(0.0f, 0.0f, 0.0f, 1.0f);
        pos.transform(poseStack.last().pose());
        GL11.glGetFloatv(GL11.GL_MODELVIEW_MATRIX, jechcompat$MODELVIEW);
        float sx = jechcompat$MODELVIEW[0] * pos.x() + jechcompat$MODELVIEW[4] * pos.y() + jechcompat$MODELVIEW[8] * pos.z() + jechcompat$MODELVIEW[12];
        float sy = jechcompat$MODELVIEW[1] * pos.x() + jechcompat$MODELVIEW[5] * pos.y() + jechcompat$MODELVIEW[9] * pos.z() + jechcompat$MODELVIEW[13];
        RenderedUiCapture.recordItem(itemStack, sx, sy);
    }
}
