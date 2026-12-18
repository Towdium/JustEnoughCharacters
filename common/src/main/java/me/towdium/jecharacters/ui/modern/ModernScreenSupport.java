package me.towdium.jecharacters.ui.modern;

import com.mojang.blaze3d.platform.Window;
import me.towdium.jecharacters.config.JechExtensionStorage;
import me.towdium.jecharacters.ui.core.InputModifiers;
import me.towdium.jecharacters.ui.core.UiSound;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Shared High-DPI adaptive scaling, sound playback, clipboard, and modifier helpers for MC 1.21.10+ / 26.x screens.
 */
public final class ModernScreenSupport {

    private static final int GLFW_MOD_SHIFT = 0x0001;
    private static final int GLFW_MOD_CONTROL = 0x0002;
    private static final int GLFW_MOD_ALT = 0x0004;
    private static final int GLFW_MOD_SUPER = 0x0008;

    private ModernScreenSupport() {
    }

    public static final class ScaleMetrics {
        public final float renderScale;
        public final int virtualWidth;
        public final int virtualHeight;

        public ScaleMetrics(float renderScale, int virtualWidth, int virtualHeight) {
            this.renderScale = renderScale;
            this.virtualWidth = virtualWidth;
            this.virtualHeight = virtualHeight;
        }
    }

    public static ScaleMetrics computeAdaptiveScale(int screenWidth, int screenHeight) {
        Window window = Minecraft.getInstance().getWindow();
        int fbW = Math.max(1, window.getWidth());
        int fbH = Math.max(1, window.getHeight());
        double nativeScale = Math.max(1.0, window.getGuiScale());

        int targetScale = Math.max(1, (int) Math.round(nativeScale));
        while (targetScale > 1 && (fbW / (double) targetScale < 600.0 || fbH / (double) targetScale < 340.0)) {
            targetScale--;
        }

        float renderScale = (float) (targetScale / nativeScale);
        int virtualWidth = Math.max(320, (int) Math.ceil(screenWidth / (double) renderScale));
        int virtualHeight = Math.max(200, (int) Math.ceil(screenHeight / (double) renderScale));
        return new ScaleMetrics(renderScale, virtualWidth, virtualHeight);
    }

    public static void playSound(UiSound sound) {
        float pitch;
        switch (sound) {
            case TOGGLE_ON:
                pitch = 1.15f;
                break;
            case TOGGLE_OFF:
                pitch = 0.88f;
                break;
            case TAB_SWITCH:
                pitch = 1.08f;
                break;
            case SAVE:
                pitch = 1.25f;
                break;
            case ERROR:
                pitch = 0.65f;
                break;
            case CLICK:
            default:
                pitch = 1.0f;
                break;
        }
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch));
    }

    public static String getClipboard() {
        return Minecraft.getInstance().keyboardHandler.getClipboard();
    }

    public static void setClipboard(String text) {
        Minecraft.getInstance().keyboardHandler.setClipboard(text == null ? "" : text);
    }

    public static float effectiveGuiScale(float renderScale) {
        return (float) (Minecraft.getInstance().getWindow().getGuiScale() * renderScale);
    }

    public static int mapGlfwModifiers(int glfwMods) {
        int mods = 0;
        if ((glfwMods & GLFW_MOD_SHIFT) != 0) mods |= InputModifiers.SHIFT;
        if ((glfwMods & GLFW_MOD_CONTROL) != 0) mods |= InputModifiers.CTRL;
        if ((glfwMods & GLFW_MOD_ALT) != 0) mods |= InputModifiers.ALT;
        if ((glfwMods & GLFW_MOD_SUPER) != 0) mods |= InputModifiers.SUPER;
        return mods;
    }

    public static boolean openConfigFolder() {
        try {
            Path dir = JechExtensionStorage.configDir().toAbsolutePath();
            Files.createDirectories(dir);
            String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            ProcessBuilder pb;
            if (os.contains("mac")) {
                pb = new ProcessBuilder("open", dir.toString());
            } else if (os.contains("win")) {
                pb = new ProcessBuilder("explorer.exe", dir.toString());
            } else {
                pb = new ProcessBuilder("xdg-open", dir.toString());
            }
            pb.start();
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
