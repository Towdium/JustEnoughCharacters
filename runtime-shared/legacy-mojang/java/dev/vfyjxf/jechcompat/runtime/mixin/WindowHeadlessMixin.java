package dev.vfyjxf.jechcompat.runtime.mixin;

import com.mojang.blaze3d.platform.Window;
import dev.vfyjxf.jechcompat.runtime.engine.HeadlessWindowHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps the GLFW window hidden and unfocused in headless mode (1.18.2 - 1.20.1). */
@Mixin(Window.class)
public abstract class WindowHeadlessMixin {

    @Inject(
            method = "<init>",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/lwjgl/glfw/GLFW;glfwCreateWindow(IILjava/lang/CharSequence;JJ)J",
                    remap = false
            ),
            require = 0
    )
    private void jechcompatHideWindowInit(CallbackInfo ci) {
        HeadlessWindowHelper.applyGlfwHeadlessHints();
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void jechcompatEnsureHiddenAfterInit(CallbackInfo ci) {
        if (HeadlessWindowHelper.isHeadless()) {
            HeadlessWindowHelper.hideWindowHandle(((Window) (Object) this).getWindow());
        }
    }
}
