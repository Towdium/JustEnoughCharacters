package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.JechCompatMod;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Bridges GameRenderer.render frame boundaries into RenderedUiCapture and CompatRunner on Fabric. */
@Mixin(GameRenderer.class)
public abstract class GameRendererFrameMixin {

    @Inject(method = "render", at = @At("HEAD"))
    private void jechCompat$onRenderPre(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
        JechCompatMod.onRenderFramePre();
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void jechCompat$onRenderPost(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
        JechCompatMod.onRenderFramePost();
    }
}
