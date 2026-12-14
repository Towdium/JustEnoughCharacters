package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Captures every submitted GUI text state in MC 26.1.2+, including ActiveTextCollector /
 * RenderingTextCollector (LanguageSelectScreen, PackSelectionScreen, StringWidget, etc.).
 */
@Mixin(GuiRenderState.class)
public abstract class GuiRenderStateCaptureMixin {

    @Inject(method = "addText", at = @At("HEAD"))
    private void jechcompatCaptureAddedText(GuiTextRenderState textState, CallbackInfo ci) {
        if (!RenderedUiCapture.isEnabled() || textState == null) {
            return;
        }
        GuiTextRenderStateAccessor acc = (GuiTextRenderStateAccessor) (Object) textState;
        FormattedCharSequence seq = acc.jechcompat$getText();
        if (seq == null) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        seq.accept((idx, style, codePoint) -> {
            sb.appendCodePoint(codePoint);
            return true;
        });
        if (!sb.isEmpty()) {
            float tx = acc.jechcompat$getX() + (textState.pose != null ? textState.pose.m20() : 0f);
            float ty = acc.jechcompat$getY() + (textState.pose != null ? textState.pose.m21() : 0f);
            RenderedUiCapture.recordText(sb.toString(), tx, ty);
        }
    }
}
