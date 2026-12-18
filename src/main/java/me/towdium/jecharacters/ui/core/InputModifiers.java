package me.towdium.jecharacters.ui.core;

/**
 * Keyboard modifier bitmask flags passed with pointer and key events.
 */
public final class InputModifiers {

    public static final int SHIFT = 1;
    public static final int CTRL = 2;
    public static final int ALT = 4;
    public static final int SUPER = 8;

    private InputModifiers() {
    }

    public static boolean hasShift(int mods) {
        return (mods & SHIFT) != 0;
    }

    public static boolean hasControlOrSuper(int mods) {
        return (mods & (CTRL | SUPER)) != 0;
    }

    public static boolean hasAlt(int mods) {
        return (mods & ALT) != 0;
    }
}
