package dev.vfyjxf.jechcompat.runtime.engine;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.items.IItemHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Forge platform hooks for MC 1.18.2 - 1.20.1 (handles 1.18 vs 1.19/1.20 ForgeHooksClient/Capability diffs). */
public final class PlatformHooks {

    private static final Logger LOG = LoggerFactory.getLogger("jech-compat");

    private static final Method MOUSE_CLICK_PRE = findHook("onScreenMouseClickedPre", "onGuiMouseClickedPre", Screen.class, double.class, double.class, int.class);
    private static final Method MOUSE_CLICK_POST = findHook("onScreenMouseClickedPost", "onGuiMouseClickedPost", Screen.class, double.class, double.class, int.class, boolean.class);
    private static final Method MOUSE_RELEASE_PRE = findHook("onScreenMouseReleasedPre", "onGuiMouseReleasedPre", Screen.class, double.class, double.class, int.class);
    private static final Method MOUSE_RELEASE_POST = findHook("onScreenMouseReleasedPost", "onGuiMouseReleasedPost", Screen.class, double.class, double.class, int.class, boolean.class);
    private static final Method KEY_PRESS_PRE = findHook("onScreenKeyPressedPre", "onGuiKeyPressedPre", Screen.class, int.class, int.class, int.class);
    private static final Method KEY_PRESS_POST = findHook("onScreenKeyPressedPost", "onGuiKeyPressedPost", Screen.class, int.class, int.class, int.class);
    private static final Method KEY_RELEASE_PRE = findHook("onScreenKeyReleasedPre", "onGuiKeyReleasedPre", Screen.class, int.class, int.class, int.class);
    private static final Method KEY_RELEASE_POST = findHook("onScreenKeyReleasedPost", "onGuiKeyReleasedPost", Screen.class, int.class, int.class, int.class);
    private static final Method CHAR_TYPED_PRE = findHook("onScreenCharTypedPre", "onGuiCharTypedPre", Screen.class, char.class, int.class);
    private static final Method CHAR_TYPED_POST = findHook("onScreenCharTypedPost", "onGuiCharTypedPost", Screen.class, char.class, int.class);

    private static final Capability<IItemHandler> ITEM_HANDLER_CAP = resolveItemHandlerCap();

    private PlatformHooks() {}

    public static void dispatchMouseClick(Screen screen, float xGui, float yGui, int button) {
        boolean clickHandled = invokeBool(MOUSE_CLICK_PRE, screen, (double) xGui, (double) yGui, button);
        if (!clickHandled) {
            clickHandled = screen.mouseClicked(xGui, yGui, button);
            invokeVoid(MOUSE_CLICK_POST, screen, (double) xGui, (double) yGui, button, clickHandled);
        }
        boolean releaseHandled = invokeBool(MOUSE_RELEASE_PRE, screen, (double) xGui, (double) yGui, button);
        if (!releaseHandled) {
            releaseHandled = screen.mouseReleased(xGui, yGui, button);
            invokeVoid(MOUSE_RELEASE_POST, screen, (double) xGui, (double) yGui, button, releaseHandled);
        }
    }

    public static void dispatchKeyPress(Screen screen, int keyCode, int mods) {
        if (!invokeBool(KEY_PRESS_PRE, screen, keyCode, 0, mods)) {
            if (!screen.keyPressed(keyCode, 0, mods)) {
                invokeVoid(KEY_PRESS_POST, screen, keyCode, 0, mods);
            }
        }
        if (!invokeBool(KEY_RELEASE_PRE, screen, keyCode, 0, mods)) {
            if (!screen.keyReleased(keyCode, 0, mods)) {
                invokeVoid(KEY_RELEASE_POST, screen, keyCode, 0, mods);
            }
        }
    }

    public static void dispatchCharTyped(Screen screen, char c, int mods) {
        if (!invokeBool(CHAR_TYPED_PRE, screen, c, mods)) {
            if (!screen.charTyped(c, mods)) {
                invokeVoid(CHAR_TYPED_POST, screen, c, mods);
            }
        }
    }

    public static boolean insertIntoModInventory(
            ServerLevel level,
            BlockPos pos,
            BlockEntity be,
            Direction side,
            ItemStack stack,
            int slot
    ) {
        if (be == null || ITEM_HANDLER_CAP == null) return false;
        IItemHandler handler = be.getCapability(ITEM_HANDLER_CAP, side).orElse(null);
        if (handler == null) return false;
        if (slot >= 0 && slot < handler.getSlots()) {
            ItemStack rem = handler.insertItem(slot, stack, false);
            if (!rem.isEmpty()) {
                LOG.warn("IItemHandler slot {} rejected {}x {}", slot, rem.getCount(), rem.getHoverName().getString());
            }
            return true;
        }
        ItemStack remaining = stack;
        for (int i = 0; i < handler.getSlots() && !remaining.isEmpty(); i++) {
            remaining = handler.insertItem(i, remaining, false);
        }
        if (!remaining.isEmpty()) {
            LOG.warn("IItemHandler could not accept {}x {}", remaining.getCount(), remaining.getHoverName().getString());
        }
        return true;
    }

    private static Method findHook(String primary, String fallback, Class<?>... params) {
        for (String name : new String[]{primary, fallback}) {
            try {
                Method m = ForgeHooksClient.class.getMethod(name, params);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
            }
        }
        return null;
    }

    private static boolean invokeBool(Method m, Object... args) {
        if (m == null) return false;
        try {
            Object res = m.invoke(null, args);
            return Boolean.TRUE.equals(res);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void invokeVoid(Method m, Object... args) {
        if (m == null) return;
        try {
            m.invoke(null, args);
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings("unchecked")
    private static Capability<IItemHandler> resolveItemHandlerCap() {
        String[][] candidates = {
                {"net.minecraftforge.common.capabilities.ForgeCapabilities", "ITEM_HANDLER"},
                {"net.minecraftforge.items.CapabilityItemHandler", "ITEM_HANDLER_CAPABILITY"}
        };
        for (String[] pair : candidates) {
            try {
                Class<?> cls = Class.forName(pair[0]);
                Field f = cls.getField(pair[1]);
                Object val = f.get(null);
                if (val instanceof Capability<?> cap) {
                    return (Capability<IItemHandler>) cap;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }
}
