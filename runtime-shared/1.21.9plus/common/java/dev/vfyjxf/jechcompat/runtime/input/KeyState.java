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

    private static final boolean IS_MAC =
            System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("mac");

    public static int modifierMask() {
        int mask = 0;
        if (shiftDown) mask |= dev.vfyjxf.jechcompat.runtime.engine.McVersionCompat.modShift();
        // On macOS, MC 1.21.9+ InputWithModifiers.hasControlDownWithQuirk() checks
        // MOD_SUPER for select-all/copy/paste, while some mods check MOD_CONTROL.
        if (ctrlDown) {
            int ctrl = dev.vfyjxf.jechcompat.runtime.engine.McVersionCompat.modControl();
            int sup = dev.vfyjxf.jechcompat.runtime.engine.McVersionCompat.modSuper();
            mask |= IS_MAC ? (ctrl | sup) : ctrl;
        }
        if (altDown) mask |= dev.vfyjxf.jechcompat.runtime.engine.McVersionCompat.modAlt();
        return mask;
    }
}
