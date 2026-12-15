package dev.vfyjxf.jechcompat.runtime.input;

/** Virtual keyboard modifier seam overriding Screen.hasControlDown/hasShiftDown/hasAltDown in headless mode. */
public final class KeyState {

    private static volatile Object owner;
    private static volatile boolean ctrlDown;
    private static volatile boolean shiftDown;
    private static volatile boolean altDown;

    private KeyState() {}

    public static void install(Object token) {
        owner = token;
        resetModifiers();
    }

    public static void uninstall(Object token) {
        if (owner == token) {
            owner = null;
            resetModifiers();
        }
    }

    public static boolean isInstalled() {
        return owner != null;
    }

    public static void resetModifiers() {
        ctrlDown = false;
        shiftDown = false;
        altDown = false;
    }

    public static void setCtrlDown(boolean value) {
        ctrlDown = value;
    }

    public static void setShiftDown(boolean value) {
        shiftDown = value;
    }

    public static void setAltDown(boolean value) {
        altDown = value;
    }

    public static boolean isCtrlDown() {
        return ctrlDown;
    }

    public static boolean isShiftDown() {
        return shiftDown;
    }

    public static boolean isAltDown() {
        return altDown;
    }

    public static int modifierMask() {
        int mask = 0;
        if (shiftDown) mask |= 1;
        if (ctrlDown) mask |= 2;
        if (altDown) mask |= 4;
        return mask;
    }
}
