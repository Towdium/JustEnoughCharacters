package dev.vfyjxf.jechcompat.runtime.input;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.neoforged.neoforge.client.ClientHooks;

/** Headless-safe synthetic screen input driver dispatching through NeoForge 1.21.9+ ScreenEvent hooks. */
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
        int nativeButton = switch (button) {
            case 0 -> InputConstants.MOUSE_BUTTON_LEFT;
            case 1 -> InputConstants.MOUSE_BUTTON_RIGHT;
            case 2 -> InputConstants.MOUSE_BUTTON_MIDDLE;
            default -> button;
        };
        int mods = KeyState.modifierMask();
        MouseButtonEvent event = new MouseButtonEvent(xGui, yGui, new MouseButtonInfo(nativeButton, mods));
        RawInputGate.runSynthetic(() -> {
            boolean clickHandled = ClientHooks.onScreenMouseClickedPre(screen, event, false);
            if (!clickHandled) {
                clickHandled = screen.mouseClicked(event, false);
                ClientHooks.onScreenMouseClickedPost(screen, event, false, clickHandled);
            }
            boolean releaseHandled = ClientHooks.onScreenMouseReleasedPre(screen, event);
            if (!releaseHandled) {
                releaseHandled = screen.mouseReleased(event);
                ClientHooks.onScreenMouseReleasedPost(screen, event, releaseHandled);
            }
        });
    }

    public void pressKey(Screen screen, int keyCode) {
        if (screen == null) return;
        int mods = KeyState.modifierMask();
        KeyEvent event = dev.vfyjxf.jechcompat.runtime.engine.McVersionCompat.keyEvent(keyCode, mods);
        RawInputGate.runSynthetic(() -> {
            if (!ClientHooks.onScreenKeyPressedPre(screen, event)) {
                if (!screen.keyPressed(event)) {
                    ClientHooks.onScreenKeyPressedPost(screen, event);
                }
            }
            if (!ClientHooks.onScreenKeyReleasedPre(screen, event)) {
                if (!screen.keyReleased(event)) {
                    ClientHooks.onScreenKeyReleasedPost(screen, event);
                }
            }
        });
    }

    public void selectAllAndClear(Screen screen) {
        if (screen == null) return;
        KeyState.setCtrlDown(true);
        try {
            pressKey(screen, InputConstants.KEY_A);
        } finally {
            KeyState.setCtrlDown(false);
        }
        pressKey(screen, InputConstants.KEY_BACKSPACE);
    }

    public void typeText(Screen screen, String text) {
        if (screen == null || text == null) return;
        int mods = KeyState.modifierMask();
        RawInputGate.runSynthetic(() -> {
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c == '\n') {
                    pressKey(screen, InputConstants.KEY_RETURN);
                } else if (c == '\t') {
                    pressKey(screen, InputConstants.KEY_TAB);
                } else {
                    CharacterEvent event = dev.vfyjxf.jechcompat.runtime.engine.McVersionCompat.charEvent(c, mods);
                    if (!ClientHooks.onScreenCharTypedPre(screen, event)) {
                        if (!screen.charTyped(event)) {
                            ClientHooks.onScreenCharTypedPost(screen, event);
                        }
                    }
                }
            }
        });
    }

    public static int resolveKeyCode(String keyName) {
        if (keyName == null) return InputConstants.UNKNOWN.getValue();
        String k = keyName.trim().toUpperCase();
        return switch (k) {
            case "ENTER", "RETURN" -> InputConstants.KEY_RETURN;
            case "ESC", "ESCAPE" -> InputConstants.KEY_ESCAPE;
            case "TAB" -> InputConstants.KEY_TAB;
            case "BACKSPACE" -> InputConstants.KEY_BACKSPACE;
            case "DELETE" -> InputConstants.KEY_DELETE;
            case "SPACE" -> InputConstants.KEY_SPACE;
            case "E" -> InputConstants.KEY_E;
            case "F" -> InputConstants.KEY_F;
            case "A" -> InputConstants.KEY_A;
            default -> {
                if (k.length() == 1 && k.charAt(0) >= 'A' && k.charAt(0) <= 'Z') {
                    yield InputConstants.KEY_A + (k.charAt(0) - 'A');
                }
                if (k.length() == 1 && k.charAt(0) >= '0' && k.charAt(0) <= '9') {
                    yield InputConstants.KEY_0 + (k.charAt(0) - '0');
                }
                yield InputConstants.UNKNOWN.getValue();
            }
        };
    }
}
