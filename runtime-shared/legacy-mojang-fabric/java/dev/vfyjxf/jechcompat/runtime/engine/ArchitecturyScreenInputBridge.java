package dev.vfyjxf.jechcompat.runtime.engine;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Replays Architectury's screen input events for synthetic input, whose direct Screen calls skip the KeyboardHandler/MouseHandler mixins. */
final class ArchitecturyScreenInputBridge {
    private static final String EVENT_CLASS = "dev.architectury.event.events.client.ClientScreenInputEvent";
    private static final String EVENT_API = "dev.architectury.event.Event";
    private static final boolean AVAILABLE = classExists(EVENT_CLASS);

    private ArchitecturyScreenInputBridge() {}

    static boolean available() {
        return AVAILABLE;
    }

    static void dispatchMouseClick(Screen screen, float x, float y, int button) {
        Minecraft mc = Minecraft.getInstance();
        boolean clicked = present(invoke("MOUSE_CLICKED_PRE", "MouseClicked", mc, screen, (double) x, (double) y, button));
        if (!clicked) {
            clicked = screen.mouseClicked(x, y, button);
            if (!clicked) present(invoke("MOUSE_CLICKED_POST", "MouseClicked", mc, screen, (double) x, (double) y, button));
        }
        boolean released = present(invoke("MOUSE_RELEASED_PRE", "MouseReleased", mc, screen, (double) x, (double) y, button));
        if (!released) {
            released = screen.mouseReleased(x, y, button);
            if (!released) present(invoke("MOUSE_RELEASED_POST", "MouseReleased", mc, screen, (double) x, (double) y, button));
        }
    }

    static void dispatchKeyPress(Screen screen, int keyCode, int mods) {
        Minecraft mc = Minecraft.getInstance();
        boolean pressed = present(invoke("KEY_PRESSED_PRE", "KeyPressed", mc, screen, keyCode, 0, mods));
        if (!pressed) {
            pressed = screen.keyPressed(keyCode, 0, mods);
            if (!pressed) present(invoke("KEY_PRESSED_POST", "KeyPressed", mc, screen, keyCode, 0, mods));
        }
        boolean released = present(invoke("KEY_RELEASED_PRE", "KeyReleased", mc, screen, keyCode, 0, mods));
        if (!released) {
            released = screen.keyReleased(keyCode, 0, mods);
            if (!released) present(invoke("KEY_RELEASED_POST", "KeyReleased", mc, screen, keyCode, 0, mods));
        }
    }

    static void dispatchCharTyped(Screen screen, char c, int mods) {
        Minecraft mc = Minecraft.getInstance();
        if (present(invoke("CHAR_TYPED_PRE", "KeyTyped", mc, screen, c, mods))) return;
        if (screen.charTyped(c, mods)) return;
        present(invoke("CHAR_TYPED_POST", "KeyTyped", mc, screen, c, mods));
    }

    private static Object invoke(String fieldName, String interfaceName, Object... args) {
        try {
            Object event = Class.forName(EVENT_CLASS).getField(fieldName).get(null);
            Object invoker = Class.forName(EVENT_API).getMethod("invoker").invoke(event);
            if (invoker == null) return null;
            Class<?> api = Class.forName(EVENT_CLASS + "$" + interfaceName);
            Method listener = null;
            for (Method m : api.getDeclaredMethods()) {
                if (Modifier.isAbstract(m.getModifiers())) {
                    listener = m;
                    break;
                }
            }
            if (listener == null) return null;
            return listener.invoke(invoker, args);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean present(Object result) {
        if (result == null) return false;
        try {
            return (Boolean) result.getClass().getMethod("isPresent").invoke(result);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean classExists(String name) {
        try {
            Class.forName(name, false, ArchitecturyScreenInputBridge.class.getClassLoader());
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
