package dev.vfyjxf.jechcompat.runtime.input;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.ClientHooks;
import org.lwjgl.glfw.GLFW;

/** Headless-safe synthetic screen input driver dispatching through NeoForge ScreenEvent hooks. */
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
            boolean clickHandled = ClientHooks.onScreenMouseClickedPre(screen, xGui, yGui, button);
            if (!clickHandled) {
                clickHandled = screen.mouseClicked(xGui, yGui, button);
                ClientHooks.onScreenMouseClickedPost(screen, xGui, yGui, button, clickHandled);
            }
            boolean releaseHandled = ClientHooks.onScreenMouseReleasedPre(screen, xGui, yGui, button);
            if (!releaseHandled) {
                releaseHandled = screen.mouseReleased(xGui, yGui, button);
                ClientHooks.onScreenMouseReleasedPost(screen, xGui, yGui, button, releaseHandled);
            }
        });
    }

    public void pressKey(Screen screen, int keyCode) {
        if (screen == null) return;
        int mods = KeyState.modifierMask();
        RawInputGate.runSynthetic(() -> {
            if (!ClientHooks.onScreenKeyPressedPre(screen, keyCode, 0, mods)) {
                if (!screen.keyPressed(keyCode, 0, mods)) {
                    ClientHooks.onScreenKeyPressedPost(screen, keyCode, 0, mods);
                }
            }
            if (!ClientHooks.onScreenKeyReleasedPre(screen, keyCode, 0, mods)) {
                if (!screen.keyReleased(keyCode, 0, mods)) {
                    ClientHooks.onScreenKeyReleasedPost(screen, keyCode, 0, mods);
                }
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
                    if (!ClientHooks.onScreenCharTypedPre(screen, c, mods)) {
                        if (!screen.charTyped(c, mods)) {
                            ClientHooks.onScreenCharTypedPost(screen, c, mods);
                        }
                    }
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
