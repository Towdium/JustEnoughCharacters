package dev.vfyjxf.jechcompat.runtime.engine;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Fabric platform hooks for MC 1.18.2 - 1.20.1. */
public final class PlatformHooks {

    private PlatformHooks() {}

    public static void dispatchMouseClick(Screen screen, float xGui, float yGui, int button) {
        if (ArchitecturyScreenInputBridge.available()) {
            ArchitecturyScreenInputBridge.dispatchMouseClick(screen, xGui, yGui, button);
            return;
        }
        screen.mouseClicked(xGui, yGui, button);
        screen.mouseReleased(xGui, yGui, button);
    }

    public static void dispatchKeyPress(Screen screen, int keyCode, int mods) {
        if (ArchitecturyScreenInputBridge.available()) {
            ArchitecturyScreenInputBridge.dispatchKeyPress(screen, keyCode, mods);
            return;
        }
        screen.keyPressed(keyCode, 0, mods);
        screen.keyReleased(keyCode, 0, mods);
    }

    public static void dispatchCharTyped(Screen screen, char c, int mods) {
        if (ArchitecturyScreenInputBridge.available()) {
            ArchitecturyScreenInputBridge.dispatchCharTyped(screen, c, mods);
            return;
        }
        screen.charTyped(c, mods);
    }

    public static boolean insertIntoModInventory(
            ServerLevel level,
            BlockPos pos,
            BlockEntity be,
            Direction side,
            ItemStack stack,
            int slot
    ) {
        return false;
    }
}
