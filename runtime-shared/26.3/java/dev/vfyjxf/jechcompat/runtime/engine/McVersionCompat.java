package dev.vfyjxf.jechcompat.runtime.engine;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.StringReader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.item.ItemInput;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.world.Difficulty;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.util.Optional;

/** MC 26.3+ unobfuscated version adapter (ServerLevel.getStructureTemplateManager). */
public final class McVersionCompat {

    private McVersionCompat() {}

    public static Screen currentScreen(Minecraft mc) {
        return mc.gui.screen();
    }

    public static void setScreen(Minecraft mc, Screen screen) {
        if (screen == null && mc.gui.screen() == null) {
            return;
        }
        try {
            mc.gui.setScreen(screen);
        } catch (NullPointerException e) {
            // Fabric API 26.2+ GuiMixin.onScreenRemove invokes ScreenEvents.remove(this.screen)
            // after Screen.removed(); if a mod screen (e.g. Easy NPC PresetBrowserScreen)
            // re-entrantly clears the screen inside removed(), this.screen is already null.
            if (screen == null && mc.gui.screen() == null) {
                return;
            }
            throw e;
        }
    }

    public static boolean hasOverlay(Minecraft mc) {
        return mc.gui.overlay() != null;
    }

    public static RenderTarget mainRenderTarget(Minecraft mc) {
        return mc.gameRenderer.mainRenderTarget();
    }

    public static CharacterEvent charEvent(int codepoint, int modifiers) {
        return new CharacterEvent(codepoint);
    }

    public static net.minecraft.client.input.KeyEvent keyEvent(int keyCode, int modifiers) {
        int sdlKeycode = (keyCode >= InputConstants.KEY_A && keyCode <= InputConstants.KEY_Z)
                ? ('a' + (keyCode - InputConstants.KEY_A))
                : 0;
        return new net.minecraft.client.input.KeyEvent(keyCode, sdlKeycode, modifiers);
    }

    public static int modShift() {
        return InputConstants.MOD_SHIFT;
    }

    public static int modControl() {
        return InputConstants.MOD_CONTROL;
    }

    public static int modAlt() {
        return InputConstants.MOD_ALT;
    }

    public static int modSuper() {
        return InputConstants.MOD_SUPER;
    }

    public static void quickMoveSlot(Minecraft mc, int containerId, int slotIndex) {
        mc.gameMode.handleContainerInput(containerId, slotIndex, 0, ContainerInput.QUICK_MOVE, mc.player);
    }

    public static ItemStack parseItemStack(ServerLevel level, String raw, int count) throws Exception {
        ItemParser parser = new ItemParser(level.registryAccess());
        ItemInput parsed = parser.parse(new StringReader(raw));
        return parsed.createItemStack(Math.max(1, count));
    }

    public static CommandSourceStack withOpPermission(CommandSourceStack source) {
        return source.withPermission(LevelBasedPermissionSet.OWNER);
    }

    public static String blockIdString(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).toString();
    }

    public static Optional<StructureTemplate> findStructureTemplate(ServerLevel level, String id) {
        return level.getStructureTemplateManager().get(Identifier.parse(id));
    }

    public static void createFreshFlatWorld(Minecraft mc, String worldName, long fixedSeed) {
        LevelSettings settings = new LevelSettings(
                worldName,
                GameType.CREATIVE,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false),
                true,
                WorldDataConfiguration.DEFAULT
        );
        WorldOptions options = new WorldOptions(fixedSeed, false, false);
        mc.createWorldOpenFlows().createFreshLevel(
                worldName,
                settings,
                options,
                McVersionCompat::flatDimensions,
                currentScreen(mc)
        );
    }

    public static void pinWorldRules(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        GameRules rules = overworld.getGameRules();
        rules.set(GameRules.ADVANCE_TIME, false, server);
        rules.set(GameRules.ADVANCE_WEATHER, false, server);
        rules.set(GameRules.SPAWN_MOBS, false, server);
        rules.set(GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER, 0, server);
        rules.set(GameRules.SEND_COMMAND_FEEDBACK, false, server);
        overworld.resetWeatherCycle();
    }

    private static WorldDimensions flatDimensions(HolderLookup.Provider registry) {
        return registry.lookupOrThrow(Registries.WORLD_PRESET)
                .getOrThrow(WorldPresets.FLAT)
                .value()
                .createWorldDimensions();
    }
}
