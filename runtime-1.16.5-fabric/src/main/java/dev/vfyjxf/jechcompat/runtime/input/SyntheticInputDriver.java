package dev.vfyjxf.jechcompat.runtime.input;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;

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
            screen.mouseClicked(xGui, yGui, button);
            screen.mouseReleased(xGui, yGui, button);
        });
    }

    public void pressKey(Screen screen, int keyCode) {
        if (screen == null) return;
        final int mods = KeyState.modifierMask();
        RawInputGate.runSynthetic(() -> {
            screen.keyPressed(keyCode, 0, mods);
            screen.keyReleased(keyCode, 0, mods);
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
        final int mods = KeyState.modifierMask();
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
        if ("ENTER".equals(k) || "RETURN".equals(k)) return GLFW.GLFW_KEY_ENTER;
        if ("ESC".equals(k) || "ESCAPE".equals(k)) return GLFW.GLFW_KEY_ESCAPE;
        if ("TAB".equals(k)) return GLFW.GLFW_KEY_TAB;
        if ("BACKSPACE".equals(k)) return GLFW.GLFW_KEY_BACKSPACE;
        if ("DELETE".equals(k)) return GLFW.GLFW_KEY_DELETE;
        if ("SPACE".equals(k)) return GLFW.GLFW_KEY_SPACE;
        if (k.length() == 1 && k.charAt(0) >= 'A' && k.charAt(0) <= 'Z') {
            return GLFW.GLFW_KEY_A + (k.charAt(0) - 'A');
        }
        if (k.length() == 1 && k.charAt(0) >= '0' && k.charAt(0) <= '9') {
            return GLFW.GLFW_KEY_0 + (k.charAt(0) - '0');
        }
        return GLFW.GLFW_KEY_UNKNOWN;
    }
}
