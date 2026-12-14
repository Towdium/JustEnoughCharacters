package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.input.KeyState;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Overrides modifier queries on Minecraft so synthetic Ctrl+A and Shift-click work headless (MC 1.21.9+). */
@Mixin(Minecraft.class)
public abstract class ScreenModifierMixin {

    @Inject(method = "hasControlDown()Z", at = @At("RETURN"), cancellable = true)
    private void jechcompatVirtualControl(CallbackInfoReturnable<Boolean> info) {
        if (KeyState.isInstalled()) {
            info.setReturnValue(KeyState.isCtrlDown());
        }
    }

    @Inject(method = "hasShiftDown()Z", at = @At("RETURN"), cancellable = true)
    private void jechcompatVirtualShift(CallbackInfoReturnable<Boolean> info) {
        if (KeyState.isInstalled()) {
            info.setReturnValue(KeyState.isShiftDown());
        }
    }

    @Inject(method = "hasAltDown()Z", at = @At("RETURN"), cancellable = true)
    private void jechcompatVirtualAlt(CallbackInfoReturnable<Boolean> info) {
        if (KeyState.isInstalled()) {
            info.setReturnValue(KeyState.isAltDown());
        }
    }
}
