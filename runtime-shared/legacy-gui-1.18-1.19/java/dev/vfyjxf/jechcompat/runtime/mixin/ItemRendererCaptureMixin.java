package dev.vfyjxf.jechcompat.runtime.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Vector4f;
import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Captures GUI-rendered ItemStacks in MC 1.18.2 - 1.19.2 (both renderGuiItem and batched TransformType.GUI renders). */
@Mixin(ItemRenderer.class)
public abstract class ItemRendererCaptureMixin {

    @Unique
    private boolean jechcompat$inRenderGuiItem;

    @Inject(
            method = "renderGuiItem(Lnet/minecraft/world/item/ItemStack;IILnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At("HEAD")
    )
    private void jechcompatCaptureGuiItem(
            ItemStack itemStack,
            int x,
            int y,
            BakedModel model,
            CallbackInfo ci
    ) {
        this.jechcompat$inRenderGuiItem = true;
        if (!RenderedUiCapture.isEnabled() || itemStack == null || itemStack.isEmpty()) return;
        Vector4f pos = new Vector4f(x + 8.0f, y + 8.0f, 0.0f, 1.0f);
        pos.transform(RenderSystem.getModelViewStack().last().pose());
        RenderedUiCapture.recordItem(itemStack, pos.x(), pos.y());
    }

    @Inject(
            method = "renderGuiItem(Lnet/minecraft/world/item/ItemStack;IILnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At("RETURN")
    )
    private void jechcompatEndGuiItem(
            ItemStack itemStack,
            int x,
            int y,
            BakedModel model,
            CallbackInfo ci
    ) {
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
        pos.transform(RenderSystem.getModelViewStack().last().pose());
        RenderedUiCapture.recordItem(itemStack, pos.x(), pos.y());
    }
}
