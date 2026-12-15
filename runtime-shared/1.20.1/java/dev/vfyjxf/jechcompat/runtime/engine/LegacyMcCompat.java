package dev.vfyjxf.jechcompat.runtime.engine;

import com.mojang.brigadier.StringReader;
import dev.vfyjxf.jechcompat.api.spec.SceneSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.BlockHitResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.util.Optional;

/** MC 1.20.1 version adapter for shared legacy-mojang runtime. */
public final class LegacyMcCompat {

    private static final Logger LOG = LoggerFactory.getLogger("jech-compat");

    private LegacyMcCompat() {}

    public static void createFreshFlatWorld(Minecraft mc, String worldName, long seed) {
        LevelSettings settings = new LevelSettings(
                worldName,
                GameType.CREATIVE,
                false,
                Difficulty.PEACEFUL,
                true,
                new GameRules(),
                WorldDataConfiguration.DEFAULT
        );
        WorldOptions options = new WorldOptions(seed, false, false);
        mc.createWorldOpenFlows().createFreshLevel(
                worldName,
                settings,
                options,
                LegacyMcCompat::flatDimensions
        );
    }

    private static WorldDimensions flatDimensions(RegistryAccess registry) {
        return registry.registryOrThrow(Registries.WORLD_PRESET)
                .getHolderOrThrow(WorldPresets.FLAT)
                .value()
                .createWorldDimensions();
    }

    public static void openCreativeInventory(Minecraft mc, boolean searchTab) {
        CreativeModeInventoryScreen screen = new CreativeModeInventoryScreen(
                mc.player, mc.player.connection.enabledFeatures(), mc.options.operatorItemsTab().get());
        mc.setScreen(screen);
        if (searchTab) {
            selectCreativeSearchTab(screen);
        }
    }

    private static void selectCreativeSearchTab(CreativeModeInventoryScreen screen) {
        try {
            for (Method m : CreativeModeInventoryScreen.class.getDeclaredMethods()) {
                if (m.getParameterCount() == 1
                        && m.getParameterTypes()[0] == CreativeModeTab.class
                        && m.getReturnType() == void.class) {
                    m.setAccessible(true);
                    m.invoke(screen, CreativeModeTabs.searchTab());
                    return;
                }
            }
            LOG.warn("Could not find selectTab(CreativeModeTab) on CreativeModeInventoryScreen");
        } catch (Throwable t) {
            LOG.warn("Could not invoke selectTab reflectively: {}", t.getMessage());
        }
    }

    public static void runServerCommand(MinecraftServer server, CommandSourceStack source, String cmd) {
        server.getCommands().performPrefixedCommand(source, cmd);
    }

    public static String getItemKey(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    public static String getBlockKey(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).toString();
    }

    public static BlockState parseBlockState(ServerLevel level, String spec) throws Exception {
        return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), new StringReader(spec), false).blockState();
    }

    public static ItemStack parseItemStack(ServerLevel level, SceneSpec.ItemEntrySpec entry) throws Exception {
        String raw = entry.item;
        if (entry.components != null && !entry.components.isBlank()) {
            raw = raw + entry.components;
        }
        ItemParser.ItemResult parsed = ItemParser.parseForItem(BuiltInRegistries.ITEM.asLookup(), new StringReader(raw));
        ItemStack stack = new ItemStack(parsed.item(), Math.max(1, entry.count));
        if (parsed.nbt() != null) {
            stack.setTag(parsed.nbt());
        }
        return stack;
    }

    public static StructureTemplate loadStructureTemplate(ServerLevel level, CompoundTag tag) {
        StructureTemplate template = new StructureTemplate();
        template.load(BuiltInRegistries.BLOCK.asLookup(), tag);
        return template;
    }

    public static Optional<StructureTemplate> getStructureTemplate(ServerLevel level, String id) {
        return level.getStructureManager().get(new ResourceLocation(id));
    }

    public static int widgetX(AbstractWidget w) {
        return w.getX();
    }

    public static int widgetY(AbstractWidget w) {
        return w.getY();
    }

    public static boolean isWidgetFocused(AbstractWidget w) {
        return w.isFocused();
    }

    public static void setEditBoxFocused(EditBox box, boolean focused) {
        box.setFocused(focused);
    }

    public static void useItem(Minecraft mc, InteractionHand hand) {
        mc.gameMode.useItem(mc.player, hand);
    }

    public static void useItemOn(Minecraft mc, InteractionHand hand, BlockHitResult hit) {
        mc.gameMode.useItemOn(mc.player, hand, hit);
    }
}
