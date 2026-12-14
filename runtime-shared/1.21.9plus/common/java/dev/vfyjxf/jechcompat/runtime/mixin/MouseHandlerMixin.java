package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.input.CursorState;
import dev.vfyjxf.jechcompat.runtime.input.RawInputGate;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Overrides pointer queries and gates OS mouse input when synthetic input is active (MC 1.21.9+). */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {

    @Inject(method = "xpos()D", at = @At("RETURN"), cancellable = true)
    private void jechcompatVirtualCursorX(CallbackInfoReturnable<Double> info) {
        if (CursorState.isInstalled()) {
            info.setReturnValue(CursorState.toPhysicalX(CursorState.cursorX()));
        }
    }

    @Inject(method = "ypos()D", at = @At("RETURN"), cancellable = true)
    private void jechcompatVirtualCursorY(CallbackInfoReturnable<Double> info) {
        if (CursorState.isInstalled()) {
            info.setReturnValue(CursorState.toPhysicalY(CursorState.cursorY()));
        }
    }

    @Inject(method = "grabMouse()V", at = @At("HEAD"), cancellable = true)
    private void jechcompatSkipGrab(CallbackInfo info) {
        if (CursorState.isInstalled()) {
            info.cancel();
        }
    }

    @Inject(method = "onMove", at = @At("HEAD"), cancellable = true)
    private void jechcompatGateMove(CallbackInfo info) {
        if (RawInputGate.blocksNow()) {
            info.cancel();
        }
    }

    @Inject(method = "onButton(JLnet/minecraft/client/input/MouseButtonInfo;I)V", at = @At("HEAD"), cancellable = true)
    private void jechcompatGateButton(long window, MouseButtonInfo buttonInfo, int action, CallbackInfo info) {
        if (RawInputGate.blocksNow()) {
            info.cancel();
        }
    }

    @Inject(method = "onScroll(JDD)V", at = @At("HEAD"), cancellable = true)
    private void jechcompatGateScroll(long window, double xOffset, double yOffset, CallbackInfo info) {
        if (RawInputGate.blocksNow()) {
            info.cancel();
        }
    }
}
