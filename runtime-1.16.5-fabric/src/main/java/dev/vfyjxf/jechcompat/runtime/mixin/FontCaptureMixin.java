package dev.vfyjxf.jechcompat.runtime.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Vector4f;
import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Font.class)
public abstract class FontCaptureMixin {

    @Inject(method = "draw(Lcom/mojang/blaze3d/vertex/PoseStack;Ljava/lang/String;FFI)I", at = @At("HEAD"))
    private void jechcompatCaptureStr(PoseStack poseStack, String text, float x, float y, int color, CallbackInfoReturnable<Integer> cir) {
        record(poseStack, text, x, y);
    }

    @Inject(method = "drawShadow(Lcom/mojang/blaze3d/vertex/PoseStack;Ljava/lang/String;FFI)I", at = @At("HEAD"))
    private void jechcompatCaptureStrShadow(PoseStack poseStack, String text, float x, float y, int color, CallbackInfoReturnable<Integer> cir) {
        record(poseStack, text, x, y);
    }

    @Inject(method = "draw(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/network/chat/Component;FFI)I", at = @At("HEAD"))
    private void jechcompatCaptureComp(PoseStack poseStack, Component text, float x, float y, int color, CallbackInfoReturnable<Integer> cir) {
        if (text != null) record(poseStack, text.getString(), x, y);
    }

    @Inject(method = "drawShadow(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/network/chat/Component;FFI)I", at = @At("HEAD"))
    private void jechcompatCaptureCompShadow(PoseStack poseStack, Component text, float x, float y, int color, CallbackInfoReturnable<Integer> cir) {
        if (text != null) record(poseStack, text.getString(), x, y);
    }

    @Inject(method = "draw(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/util/FormattedCharSequence;FFI)I", at = @At("HEAD"))
    private void jechcompatCaptureSeq(PoseStack poseStack, FormattedCharSequence text, float x, float y, int color, CallbackInfoReturnable<Integer> cir) {
        recordSeq(poseStack, text, x, y);
    }

    @Inject(method = "drawShadow(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/util/FormattedCharSequence;FFI)I", at = @At("HEAD"))
    private void jechcompatCaptureSeqShadow(PoseStack poseStack, FormattedCharSequence text, float x, float y, int color, CallbackInfoReturnable<Integer> cir) {
        recordSeq(poseStack, text, x, y);
    }

    private static void recordSeq(PoseStack poseStack, FormattedCharSequence text, float x, float y) {
        if (!RenderedUiCapture.isEnabled() || text == null) return;
        final StringBuilder sb = new StringBuilder();
        text.accept((idx, style, codePoint) -> {
            sb.appendCodePoint(codePoint);
            return true;
        });
        if (sb.length() > 0) {
            record(poseStack, sb.toString(), x, y);
        }
    }

    private static void record(PoseStack poseStack, String text, float x, float y) {
        if (!RenderedUiCapture.isEnabled() || text == null || text.trim().isEmpty()) return;
        Vector4f pos = new Vector4f(x, y, 0.0f, 1.0f);
        pos.transform(poseStack.last().pose());
        RenderedUiCapture.recordText(text, pos.x(), pos.y());
    }
}
