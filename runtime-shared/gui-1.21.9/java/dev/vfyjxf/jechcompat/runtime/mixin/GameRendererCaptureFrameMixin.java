package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.ui.RenderedUiCapture;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Brackets {@link RenderedUiCapture} around {@link GameRenderer#render(DeltaTracker, boolean)} on MC 1.21.9–26.1.2,
 * where GUI rendering runs directly inside {@code render}.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererCaptureFrameMixin {

    @Inject(method = "render", at = @At("HEAD"))
    private void jechCompat$onRenderCapturePre(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
        RenderedUiCapture.beginFrame();
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void jechCompat$onRenderCapturePost(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
        RenderedUiCapture.endFrame();
    }
}
