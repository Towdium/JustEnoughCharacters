package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.JechCompatMod;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Bridges GameRenderer.render frame boundaries into RenderedUiCapture and CompatRunner (1.18.2 - 1.20.1). */
@Mixin(GameRenderer.class)
public abstract class GameRendererFrameMixin {

    @Inject(method = "render(FJZ)V", at = @At("HEAD"))
    private void jechcompatOnRenderPre(float partialTicks, long nanoTime, boolean renderLevel, CallbackInfo ci) {
        JechCompatMod.onRenderFramePre();
    }

    @Inject(method = "render(FJZ)V", at = @At("RETURN"))
    private void jechcompatOnRenderPost(float partialTicks, long nanoTime, boolean renderLevel, CallbackInfo ci) {
        JechCompatMod.onRenderFramePost();
    }
}
