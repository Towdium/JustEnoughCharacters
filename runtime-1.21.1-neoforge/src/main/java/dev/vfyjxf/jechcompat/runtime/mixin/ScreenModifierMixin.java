package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.input.KeyState;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Overrides static modifier queries so synthetic Ctrl+A and Shift-click work headless. */
@Mixin(Screen.class)
public abstract class ScreenModifierMixin {

    @Inject(method = "hasControlDown()Z", at = @At("RETURN"), cancellable = true)
    private static void jechcompatVirtualControl(CallbackInfoReturnable<Boolean> info) {
        if (KeyState.isInstalled()) {
            info.setReturnValue(KeyState.isCtrlDown());
        }
    }

    @Inject(method = "hasShiftDown()Z", at = @At("RETURN"), cancellable = true)
    private static void jechcompatVirtualShift(CallbackInfoReturnable<Boolean> info) {
        if (KeyState.isInstalled()) {
            info.setReturnValue(KeyState.isShiftDown());
        }
    }

    @Inject(method = "hasAltDown()Z", at = @At("RETURN"), cancellable = true)
    private static void jechcompatVirtualAlt(CallbackInfoReturnable<Boolean> info) {
        if (KeyState.isInstalled()) {
            info.setReturnValue(KeyState.isAltDown());
        }
    }
}
