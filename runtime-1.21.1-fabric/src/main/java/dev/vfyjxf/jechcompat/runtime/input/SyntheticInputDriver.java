package dev.vfyjxf.jechcompat.runtime.input;

import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;

/** Headless-safe synthetic screen input driver dispatching through Fabric Screen API events. */
public final class SyntheticInputDriver {

    private final Object token = new Object();
    private boolean installed;

    public void install() {
        if (installed) return;
        installed = true;
        CursorState.install(token);
        KeyState.install(token);
        RawInputGate.block(token);
        Minecraft mc = Minecraft.getInstance();
        if (mc.mouseHandler != null && mc.mouseHandler.isMouseGrabbed()) {
            mc.mouseHandler.releaseMouse();
        }
    }

    public void uninstall() {
        installed = false;
        RawInputGate.unblock(token);
        KeyState.uninstall(token);
        CursorState.uninstall(token);
    }

    public void moveTo(Screen screen, float xGui, float yGui) {
        CursorState.setGuiPosition(xGui, yGui);
        if (screen != null) {
            RawInputGate.runSynthetic(() -> screen.mouseMoved(xGui, yGui));
        }
    }

    public void clickAt(Screen screen, float xGui, float yGui, int button) {
        if (screen == null) return;
        moveTo(screen, xGui, yGui);
        RawInputGate.runSynthetic(() -> {
            if (ScreenMouseEvents.allowMouseClick(screen).invoker().allowMouseClick(screen, xGui, yGui, button)) {
                ScreenMouseEvents.beforeMouseClick(screen).invoker().beforeMouseClick(screen, xGui, yGui, button);
                screen.mouseClicked(xGui, yGui, button);
                ScreenMouseEvents.afterMouseClick(screen).invoker().afterMouseClick(screen, xGui, yGui, button);
            }
            if (ScreenMouseEvents.allowMouseRelease(screen).invoker().allowMouseRelease(screen, xGui, yGui, button)) {
                ScreenMouseEvents.beforeMouseRelease(screen).invoker().beforeMouseRelease(screen, xGui, yGui, button);
                screen.mouseReleased(xGui, yGui, button);
                ScreenMouseEvents.afterMouseRelease(screen).invoker().afterMouseRelease(screen, xGui, yGui, button);
            }
        });
    }

    public void pressKey(Screen screen, int keyCode) {
        if (screen == null) return;
        int mods = KeyState.modifierMask();
        RawInputGate.runSynthetic(() -> {
            if (ScreenKeyboardEvents.allowKeyPress(screen).invoker().allowKeyPress(screen, keyCode, 0, mods)) {
                ScreenKeyboardEvents.beforeKeyPress(screen).invoker().beforeKeyPress(screen, keyCode, 0, mods);
                screen.keyPressed(keyCode, 0, mods);
                ScreenKeyboardEvents.afterKeyPress(screen).invoker().afterKeyPress(screen, keyCode, 0, mods);
            }
            if (ScreenKeyboardEvents.allowKeyRelease(screen).invoker().allowKeyRelease(screen, keyCode, 0, mods)) {
                ScreenKeyboardEvents.beforeKeyRelease(screen).invoker().beforeKeyRelease(screen, keyCode, 0, mods);
                screen.keyReleased(keyCode, 0, mods);
                ScreenKeyboardEvents.afterKeyRelease(screen).invoker().afterKeyRelease(screen, keyCode, 0, mods);
            }
        });
    }

    public void selectAllAndClear(Screen screen) {
        if (screen == null) return;
        KeyState.setCtrlDown(true);
        try {
            pressKey(screen, GLFW.GLFW_KEY_A);
        } finally {
            KeyState.setCtrlDown(false);
        }
        pressKey(screen, GLFW.GLFW_KEY_BACKSPACE);
    }

    public void typeText(Screen screen, String text) {
        if (screen == null || text == null) return;
        int mods = KeyState.modifierMask();
        RawInputGate.runSynthetic(() -> {
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c == '\n') {
                    pressKey(screen, GLFW.GLFW_KEY_ENTER);
                } else if (c == '\t') {
                    pressKey(screen, GLFW.GLFW_KEY_TAB);
                } else {
                    screen.charTyped(c, mods);
                }
            }
        });
    }

    public static int resolveKeyCode(String keyName) {
        if (keyName == null) return GLFW.GLFW_KEY_UNKNOWN;
        String k = keyName.trim().toUpperCase();
        return switch (k) {
            case "ENTER", "RETURN" -> GLFW.GLFW_KEY_ENTER;
            case "ESC", "ESCAPE" -> GLFW.GLFW_KEY_ESCAPE;
            case "TAB" -> GLFW.GLFW_KEY_TAB;
            case "BACKSPACE" -> GLFW.GLFW_KEY_BACKSPACE;
            case "DELETE" -> GLFW.GLFW_KEY_DELETE;
            case "SPACE" -> GLFW.GLFW_KEY_SPACE;
            case "E" -> GLFW.GLFW_KEY_E;
            case "F" -> GLFW.GLFW_KEY_F;
            case "A" -> GLFW.GLFW_KEY_A;
            default -> {
                if (k.length() == 1 && k.charAt(0) >= 'A' && k.charAt(0) <= 'Z') {
                    yield GLFW.GLFW_KEY_A + (k.charAt(0) - 'A');
                }
                if (k.length() == 1 && k.charAt(0) >= '0' && k.charAt(0) <= '9') {
                    yield GLFW.GLFW_KEY_0 + (k.charAt(0) - '0');
                }
                yield GLFW.GLFW_KEY_UNKNOWN;
            }
        };
    }
}
