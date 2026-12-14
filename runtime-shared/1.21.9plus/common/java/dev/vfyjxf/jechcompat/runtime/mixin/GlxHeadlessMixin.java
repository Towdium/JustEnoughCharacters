package dev.vfyjxf.jechcompat.runtime.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.LongSupplier;

/** Disables macOS Cocoa menubar activation during headless GLFW initialization (MC 1.21.11-26.2). */
@Pseudo
@Mixin(targets = "com.mojang.blaze3d.platform.GLX")
public abstract class GlxHeadlessMixin {

    private static final int GLFW_COCOA_MENUBAR = 0x00051002;
    private static final int GLFW_FALSE = 0;

    @Inject(
            method = "_initGlfw()Ljava/util/function/LongSupplier;",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/lwjgl/glfw/GLFW;glfwInit()Z",
                    remap = false
            ),
            require = 0
    )
    private static void jechcompatDisableCocoaMenubar(CallbackInfoReturnable<LongSupplier> cir) {
        if (Boolean.parseBoolean(System.getProperty("jech.compat.headless", "false"))) {
            try {
                Class<?> glfw = Class.forName("org.lwjgl.glfw.GLFW");
                glfw.getMethod("glfwInitHint", int.class, int.class).invoke(null, GLFW_COCOA_MENUBAR, GLFW_FALSE);
            } catch (Throwable ignored) {
            }
        }
    }
}
