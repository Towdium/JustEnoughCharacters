package dev.vfyjxf.jechcompat.runtime.engine;

import java.lang.reflect.Method;

/** Pure-reflection helper for keeping GLFW (1.21.11-26.2) or SDL3 (26.3+) windows hidden in headless mode. */
public final class HeadlessWindowHelper {

    private static final int GLFW_FOCUSED = 0x00020001;
    private static final int GLFW_VISIBLE = 0x00020004;
    private static final int GLFW_FOCUS_ON_SHOW = 0x0002000C;
    private static final int GLFW_FALSE = 0;

    private HeadlessWindowHelper() {}

    public static boolean isHeadless() {
        return Boolean.parseBoolean(System.getProperty("jech.compat.headless", "false"));
    }

    public static void applyGlfwHeadlessHints() {
        if (!isHeadless()) return;
        try {
            Class<?> glfw = Class.forName("org.lwjgl.glfw.GLFW");
            Method hint = glfw.getMethod("glfwWindowHint", int.class, int.class);
            hint.invoke(null, GLFW_VISIBLE, GLFW_FALSE);
            hint.invoke(null, GLFW_FOCUSED, GLFW_FALSE);
            hint.invoke(null, GLFW_FOCUS_ON_SHOW, GLFW_FALSE);
        } catch (Throwable ignored) {
            // MC 26.3+ uses SDL3 instead of GLFW
        }
    }

    public static void hideWindowHandle(long handle) {
        if (!isHeadless() || handle == 0L) return;
        try {
            Class<?> glfw = Class.forName("org.lwjgl.glfw.GLFW");
            glfw.getMethod("glfwHideWindow", long.class).invoke(null, handle);
            return;
        } catch (Throwable ignored) {
            // fall through to SDL3
        }
        try {
            Class<?> sdlVideo = Class.forName("org.lwjgl.sdl.SDLVideo");
            sdlVideo.getMethod("SDL_HideWindow", long.class).invoke(null, handle);
        } catch (Throwable ignored) {
        }
    }
}
