package dev.vfyjxf.jechcompat.runtime.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Vector4f;
import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Captures GUI-rendered ItemStacks in MC 1.16.5 (both standard renderGuiItem and batched TransformType.GUI renders). */
@Mixin(ItemRenderer.class)
public abstract class ItemRendererCaptureMixin {

    @Unique
    private static final float[] jechcompat$MODELVIEW = new float[16];

    @Unique
    private boolean jechcompat$inRenderGuiItem;

    @Inject(
            method = "renderGuiItem(Lnet/minecraft/world/item/ItemStack;IILnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At("HEAD")
    )
    private void jechcompatCaptureGuiItem(ItemStack itemStack, int x, int y, BakedModel model, CallbackInfo ci) {
        this.jechcompat$inRenderGuiItem = true;
        if (!RenderedUiCapture.isEnabled() || itemStack == null || itemStack.isEmpty()) return;
        GL11.glGetFloatv(GL11.GL_MODELVIEW_MATRIX, jechcompat$MODELVIEW);
        float sx = x + 8.0f + jechcompat$MODELVIEW[12];
        float sy = y + 8.0f + jechcompat$MODELVIEW[13];
        RenderedUiCapture.recordItem(itemStack, sx, sy);
    }

    @Inject(
            method = "renderGuiItem(Lnet/minecraft/world/item/ItemStack;IILnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At("RETURN")
    )
    private void jechcompatEndGuiItem(ItemStack itemStack, int x, int y, BakedModel model, CallbackInfo ci) {
        this.jechcompat$inRenderGuiItem = false;
    }

    @Inject(
            method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/client/renderer/block/model/ItemTransforms$TransformType;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At("HEAD")
    )
    private void jechcompatCaptureBatchedGuiItem(
            ItemStack itemStack,
            ItemTransforms.TransformType transformType,
            boolean leftHand,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int combinedLight,
            int combinedOverlay,
            BakedModel model,
            CallbackInfo ci
    ) {
        if (this.jechcompat$inRenderGuiItem
                || transformType != ItemTransforms.TransformType.GUI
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
