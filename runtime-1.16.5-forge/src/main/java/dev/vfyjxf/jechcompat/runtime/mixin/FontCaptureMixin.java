package dev.vfyjxf.jechcompat.runtime.mixin;

import com.mojang.blaze3d.matrix.MatrixStack;
import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.util.IReorderingProcessor;
import net.minecraft.util.math.vector.Vector4f;
import net.minecraft.util.text.ITextComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FontRenderer.class)
public abstract class FontCaptureMixin {

    @Inject(method = "draw(Lcom/mojang/blaze3d/matrix/MatrixStack;Ljava/lang/String;FFI)I", at = @At("HEAD"))
    private void jechcompatCaptureStr(MatrixStack poseStack, String text, float x, float y, int color, CallbackInfoReturnable<Integer> cir) {
        record(poseStack, text, x, y);
    }

    @Inject(method = "drawShadow(Lcom/mojang/blaze3d/matrix/MatrixStack;Ljava/lang/String;FFI)I", at = @At("HEAD"))
    private void jechcompatCaptureStrShadow(MatrixStack poseStack, String text, float x, float y, int color, CallbackInfoReturnable<Integer> cir) {
        record(poseStack, text, x, y);
    }

    @Inject(method = "draw(Lcom/mojang/blaze3d/matrix/MatrixStack;Lnet/minecraft/util/text/ITextComponent;FFI)I", at = @At("HEAD"))
    private void jechcompatCaptureComp(MatrixStack poseStack, ITextComponent text, float x, float y, int color, CallbackInfoReturnable<Integer> cir) {
        if (text != null) record(poseStack, text.getString(), x, y);
    }

    @Inject(method = "drawShadow(Lcom/mojang/blaze3d/matrix/MatrixStack;Lnet/minecraft/util/text/ITextComponent;FFI)I", at = @At("HEAD"))
    private void jechcompatCaptureCompShadow(MatrixStack poseStack, ITextComponent text, float x, float y, int color, CallbackInfoReturnable<Integer> cir) {
        if (text != null) record(poseStack, text.getString(), x, y);
    }

    @Inject(method = "draw(Lcom/mojang/blaze3d/matrix/MatrixStack;Lnet/minecraft/util/IReorderingProcessor;FFI)I", at = @At("HEAD"))
    private void jechcompatCaptureSeq(MatrixStack poseStack, IReorderingProcessor text, float x, float y, int color, CallbackInfoReturnable<Integer> cir) {
        recordSeq(poseStack, text, x, y);
    }

    @Inject(method = "drawShadow(Lcom/mojang/blaze3d/matrix/MatrixStack;Lnet/minecraft/util/IReorderingProcessor;FFI)I", at = @At("HEAD"))
    private void jechcompatCaptureSeqShadow(MatrixStack poseStack, IReorderingProcessor text, float x, float y, int color, CallbackInfoReturnable<Integer> cir) {
        recordSeq(poseStack, text, x, y);
    }

    private static void recordSeq(MatrixStack poseStack, IReorderingProcessor text, float x, float y) {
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

    private static void record(MatrixStack poseStack, String text, float x, float y) {
        if (!RenderedUiCapture.isEnabled() || text == null || text.trim().isEmpty()) return;
        Vector4f pos = new Vector4f(x, y, 0.0f, 1.0f);
        pos.transform(poseStack.last().pose());
        RenderedUiCapture.recordText(text, pos.x(), pos.y());
    }
}
