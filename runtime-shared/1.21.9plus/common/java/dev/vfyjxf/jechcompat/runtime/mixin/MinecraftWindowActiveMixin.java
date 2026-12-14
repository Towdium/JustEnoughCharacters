package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.input.CursorState;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Reports the window as active during synthetic headless runs so keybind handlers that guard on isWindowActive() fire normally. */
@Mixin(Minecraft.class)
public abstract class MinecraftWindowActiveMixin {

    @Inject(method = "isWindowActive()Z", at = @At("RETURN"), cancellable = true)
    private void jechcompatForceWindowActive(CallbackInfoReturnable<Boolean> cir) {
        if (CursorState.isInstalled()) {
            cir.setReturnValue(true);
        }
    }
}
