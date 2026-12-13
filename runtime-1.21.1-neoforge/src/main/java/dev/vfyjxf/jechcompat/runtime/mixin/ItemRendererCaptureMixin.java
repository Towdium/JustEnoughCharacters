package dev.vfyjxf.jechcompat.runtime.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Captures every GUI-rendered ItemStack at the universal ItemRenderer funnel.
 * Covers vanilla GuiGraphics.renderItem/renderFakeItem as well as batched mod renderers (JEI, REI, EMI, AE2, LDLib, etc.).
 */
@Mixin(ItemRenderer.class)
public abstract class ItemRendererCaptureMixin {

    @Inject(
            method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At("HEAD")
    )
    private void jechcompatCaptureGuiItem(
            ItemStack itemStack,
            ItemDisplayContext displayContext,
            boolean leftHand,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int combinedLight,
            int combinedOverlay,
            BakedModel model,
            CallbackInfo ci
    ) {
        if (displayContext != ItemDisplayContext.GUI || !RenderedUiCapture.isEnabled() || itemStack == null || itemStack.isEmpty()) {
            return;
        }
        Matrix4f m = poseStack.last().pose();
        RenderedUiCapture.recordItem(itemStack, m.m30(), m.m31());
    }
}
