package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.gui.render.state.GuiTextRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Captures every submitted GUI text state in MC 1.21.10–1.21.11, including ActiveTextCollector /
 * RenderingTextCollector (LanguageSelectScreen, PackSelectionScreen, StringWidget, etc.).
 */
@Mixin(GuiRenderState.class)
public abstract class GuiRenderStateCaptureMixin {

    @Inject(method = "submitText", at = @At("HEAD"))
    private void jechcompatCaptureSubmittedText(GuiTextRenderState textState, CallbackInfo ci) {
        if (!RenderedUiCapture.isEnabled() || textState == null || textState.text == null) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        textState.text.accept((idx, style, codePoint) -> {
            sb.appendCodePoint(codePoint);
            return true;
        });
        if (!sb.isEmpty()) {
            float tx = textState.x + (textState.pose != null ? textState.pose.m20() : 0f);
            float ty = textState.y + (textState.pose != null ? textState.pose.m21() : 0f);
            RenderedUiCapture.recordText(sb.toString(), tx, ty);
        }
    }
}
