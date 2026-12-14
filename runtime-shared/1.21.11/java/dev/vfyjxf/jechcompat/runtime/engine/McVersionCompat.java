package dev.vfyjxf.jechcompat.runtime.engine;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.world.Difficulty;
import net.minecraft.world.flag.FeatureFlags;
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

/** MC 1.21.11 version adapter (Identifier, gamerules.GameRules, PermissionSet). */
public final class McVersionCompat {

    private McVersionCompat() {}

    public static Screen currentScreen(Minecraft mc) {
        return mc.screen;
    }

    public static void setScreen(Minecraft mc, Screen screen) {
        mc.setScreen(screen);
    }

    public static boolean hasOverlay(Minecraft mc) {
        return mc.getOverlay() != null;
    }

    public static RenderTarget mainRenderTarget(Minecraft mc) {
        return mc.getMainRenderTarget();
    }

    public static CharacterEvent charEvent(int codepoint, int modifiers) {
        return new CharacterEvent(codepoint, modifiers);
    }

    public static net.minecraft.client.input.KeyEvent keyEvent(int keyCode, int modifiers) {
        return new net.minecraft.client.input.KeyEvent(keyCode, 0, modifiers);
    }

    public static int modShift() {
        return 1;
    }

    public static int modControl() {
        return 2;
    }

    public static int modAlt() {
        return 4;
    }

    public static int modSuper() {
        return 8;
    }

    public static void quickMoveSlot(Minecraft mc, int containerId, int slotIndex) {
        mc.gameMode.handleInventoryMouseClick(
                containerId, slotIndex, 0,
                net.minecraft.world.inventory.ClickType.QUICK_MOVE, mc.player);
    }

    public static net.minecraft.world.item.ItemStack parseItemStack(
            ServerLevel level, String raw, int count) throws Exception {
        var parser = new net.minecraft.commands.arguments.item.ItemParser(level.registryAccess());
        var parsed = parser.parse(new com.mojang.brigadier.StringReader(raw));
        var stack = new net.minecraft.world.item.ItemStack(parsed.item(), Math.max(1, count));
        if (!parsed.components().isEmpty()) {
            stack.applyComponents(parsed.components());
        }
        return stack;
    }

    public static CommandSourceStack withOpPermission(CommandSourceStack source) {
        return source.withPermission(LevelBasedPermissionSet.OWNER);
    }

    public static String blockIdString(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).toString();
    }

    public static Optional<StructureTemplate> findStructureTemplate(ServerLevel level, String id) {
        return level.getStructureManager().get(Identifier.parse(id));
    }

    public static void createFreshFlatWorld(Minecraft mc, String worldName, long fixedSeed) {
        LevelSettings settings = new LevelSettings(
                worldName,
                GameType.CREATIVE,
                false,
                Difficulty.PEACEFUL,
                true,
                new GameRules(FeatureFlags.DEFAULT_FLAGS),
                WorldDataConfiguration.DEFAULT
        );
        WorldOptions options = new WorldOptions(fixedSeed, false, false);
        mc.createWorldOpenFlows().createFreshLevel(
                worldName,
                settings,
                options,
                McVersionCompat::flatDimensions,
                mc.screen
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
        overworld.setDayTime(6000L);
        overworld.setWeatherParameters(1_000_000, 0, false, false);
    }

    private static WorldDimensions flatDimensions(HolderLookup.Provider registry) {
        return registry.lookupOrThrow(Registries.WORLD_PRESET)
                .getOrThrow(WorldPresets.FLAT)
                .value()
                .createWorldDimensions();
    }
}
