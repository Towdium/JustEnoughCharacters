package me.towdium.jecharacters.ui.core;

/**
 * Platform-neutral virtual key codes (aligned with GLFW key codes for easy mapping from GLFW and LWJGL2).
 */
public final class KeyCodes {

    public static final int UNKNOWN = -1;
    public static final int SPACE = 32;
    public static final int A = 65;
    public static final int C = 67;
    public static final int V = 86;
    public static final int X = 88;

    public static final int ESCAPE = 256;
    public static final int ENTER = 257;
    public static final int TAB = 258;
    public static final int BACKSPACE = 259;
    public static final int INSERT = 260;
    public static final int DELETE = 261;
    public static final int RIGHT = 262;
    public static final int LEFT = 263;
    public static final int DOWN = 264;
    public static final int UP = 265;
    public static final int PAGE_UP = 266;
    public static final int PAGE_DOWN = 267;
    public static final int HOME = 268;
    public static final int END = 269;
    public static final int KP_ENTER = 335;

    private KeyCodes() {
    }

    public static boolean isEnter(int keyCode) {
        return keyCode == ENTER || keyCode == KP_ENTER;
    }
}
