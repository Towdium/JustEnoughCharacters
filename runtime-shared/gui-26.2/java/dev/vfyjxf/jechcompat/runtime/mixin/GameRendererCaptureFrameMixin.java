package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Brackets {@link RenderedUiCapture} around {@link GameRenderer#extract(DeltaTracker, boolean)} on MC 26.2+,
 * where GUI extraction (widgets, text, items) runs before {@code GameRenderer.render} and NeoForge's
 * {@code RenderFrameEvent.Pre}.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererCaptureFrameMixin {

    @Inject(method = "extract", at = @At("HEAD"))
    private void jechCompat$onExtractPre(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
        RenderedUiCapture.beginFrame();
    }

    @Inject(method = "extract", at = @At("RETURN"))
    private void jechCompat$onExtractPost(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
        RenderedUiCapture.endFrame();
    }
}
