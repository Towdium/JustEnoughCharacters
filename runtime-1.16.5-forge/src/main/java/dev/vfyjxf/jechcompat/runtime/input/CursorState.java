package dev.vfyjxf.jechcompat.runtime.input;

import net.minecraft.client.MainWindow;
import net.minecraft.client.Minecraft;

public final class CursorState {

    public static final float PARKED = -10_000f;

    private static volatile Object owner;
    private static volatile float cursorX = PARKED;
    private static volatile float cursorY = PARKED;

    private CursorState() {}

    public static void install(Object token) {
        owner = token;
        cursorX = PARKED;
        cursorY = PARKED;
    }

    public static void uninstall(Object token) {
        if (owner == token) {
            owner = null;
            cursorX = PARKED;
            cursorY = PARKED;
        }
    }

    public static boolean isInstalled() {
        return owner != null;
    }

    public static void setGuiPosition(float xGui, float yGui) {
        cursorX = xGui;
        cursorY = yGui;
    }

    public static float cursorX() {
        return cursorX;
    }

    public static float cursorY() {
        return cursorY;
    }

    public static double toPhysicalX(float xGui) {
        MainWindow window = Minecraft.getInstance().getWindow();
        if (window == null || window.getGuiScaledWidth() <= 0) {
            return xGui;
        }
        return (double) xGui * window.getScreenWidth() / window.getGuiScaledWidth();
    }

    public static double toPhysicalY(float yGui) {
        MainWindow window = Minecraft.getInstance().getWindow();
        if (window == null || window.getGuiScaledHeight() <= 0) {
            return yGui;
        }
        return (double) yGui * window.getScreenHeight() / window.getGuiScaledHeight();
    }
}
