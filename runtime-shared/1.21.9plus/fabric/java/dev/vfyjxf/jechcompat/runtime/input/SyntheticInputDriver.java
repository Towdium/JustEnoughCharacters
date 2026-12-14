package dev.vfyjxf.jechcompat.runtime.input;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;

/** Headless-safe synthetic screen input driver dispatching through Fabric 1.21.9+ Screen API events. */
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
        Minecraft mc = Minecraft.getInstance();
        long window = mc.getWindow().handle();
        double px = CursorState.toPhysicalX(xGui);
        double py = CursorState.toPhysicalY(yGui);
        RawInputGate.runSynthetic(() -> {
            dev.vfyjxf.jechcompat.runtime.mixin.MouseHandlerInvoker inv =
                    (dev.vfyjxf.jechcompat.runtime.mixin.MouseHandlerInvoker) mc.mouseHandler;
            inv.jechcompat$setXpos(px);
            inv.jechcompat$setYpos(py);
            if (!invokeMouseOnMove(mc.mouseHandler, window, px, py) && screen != null) {
                screen.mouseMoved(xGui, yGui);
            }
        });
    }

    private static boolean invokeMouseOnMove(Object mouseHandler, long window, double x, double y) {
        if (mouseHandler == null) return false;
        try {
            for (var m : mouseHandler.getClass().getDeclaredMethods()) {
                if (!"onMove".equals(m.getName())) continue;
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 3 && p[0] == long.class && p[1] == double.class && p[2] == double.class) {
                    m.setAccessible(true);
                    m.invoke(mouseHandler, window, x, y);
                    return true;
                }
                if (p.length == 5 && p[0] == long.class && p[1] == double.class && p[2] == double.class) {
                    m.setAccessible(true);
                    m.invoke(mouseHandler, window, x, y, 0.0, 0.0);
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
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
        MouseButtonInfo buttonInfo = new MouseButtonInfo(nativeButton, mods);
        Minecraft mc = Minecraft.getInstance();
        long window = mc.getWindow().handle();
        RawInputGate.runSynthetic(() -> {
            dev.vfyjxf.jechcompat.runtime.mixin.MouseHandlerInvoker inv =
                    (dev.vfyjxf.jechcompat.runtime.mixin.MouseHandlerInvoker) mc.mouseHandler;
            inv.jechcompat$onButton(window, buttonInfo, InputConstants.PRESS);
            inv.jechcompat$onButton(window, buttonInfo, InputConstants.RELEASE);
        });
    }

    public void pressKey(Screen screen, int keyCode) {
        if (screen == null) return;
        int mods = KeyState.modifierMask();
        KeyEvent event = dev.vfyjxf.jechcompat.runtime.engine.McVersionCompat.keyEvent(keyCode, mods);
        Minecraft mc = Minecraft.getInstance();
        long window = mc.getWindow().handle();
        RawInputGate.runSynthetic(() -> {
            dev.vfyjxf.jechcompat.runtime.mixin.KeyboardHandlerInvoker inv =
                    (dev.vfyjxf.jechcompat.runtime.mixin.KeyboardHandlerInvoker) mc.keyboardHandler;
            inv.jechcompat$keyPress(window, InputConstants.PRESS, event);
            inv.jechcompat$keyPress(window, InputConstants.RELEASE, event);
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
        Minecraft mc = Minecraft.getInstance();
        long window = mc.getWindow().handle();
        dev.vfyjxf.jechcompat.runtime.mixin.KeyboardHandlerInvoker inv =
                (dev.vfyjxf.jechcompat.runtime.mixin.KeyboardHandlerInvoker) mc.keyboardHandler;
        RawInputGate.runSynthetic(() -> {
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c == '\n') {
                    pressKey(screen, InputConstants.KEY_RETURN);
                } else if (c == '\t') {
                    pressKey(screen, InputConstants.KEY_TAB);
                } else {
                    inv.jechcompat$charTyped(window, dev.vfyjxf.jechcompat.runtime.engine.McVersionCompat.charEvent(c, mods));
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
