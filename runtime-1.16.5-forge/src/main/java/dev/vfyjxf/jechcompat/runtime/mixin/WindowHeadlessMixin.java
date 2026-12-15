package dev.vfyjxf.jechcompat.runtime.mixin;

import dev.vfyjxf.jechcompat.runtime.engine.HeadlessWindowHelper;
import net.minecraft.client.MainWindow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MainWindow.class)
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
            HeadlessWindowHelper.hideWindowHandle(((MainWindow) (Object) this).getWindow());
        }
    }

    @Inject(method = "setIcon(Ljava/io/InputStream;Ljava/io/InputStream;)V", at = @At("HEAD"), cancellable = true)
    private void jechcompatSkipSetIconOnMacOrHeadless(java.io.InputStream icon16, java.io.InputStream icon32, CallbackInfo ci) {
        if (HeadlessWindowHelper.isHeadless() || System.getProperty("os.name", "").toLowerCase().contains("mac")) {
            ci.cancel();
        }
    }
}
