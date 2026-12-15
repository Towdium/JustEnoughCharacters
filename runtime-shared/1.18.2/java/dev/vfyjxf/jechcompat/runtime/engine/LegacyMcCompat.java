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
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.DataPackConfig;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.WorldGenSettings;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.BlockHitResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.util.Optional;

/** MC 1.18.2 version adapter for shared legacy-mojang runtime. */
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
                DataPackConfig.DEFAULT
        );
        RegistryAccess registryAccess = RegistryAccess.builtinCopy();
        Registry<StructureSet> structureSets = registryAccess.registryOrThrow(Registry.STRUCTURE_SET_REGISTRY);
        Registry<Biome> biomes = registryAccess.registryOrThrow(Registry.BIOME_REGISTRY);
        FlatLevelGeneratorSettings flatSettings = FlatLevelGeneratorSettings.getDefault(biomes, structureSets);
        FlatLevelSource flatSource = new FlatLevelSource(structureSets, flatSettings);
        Registry<DimensionType> dimensionTypes = registryAccess.registryOrThrow(Registry.DIMENSION_TYPE_REGISTRY);
        Registry<LevelStem> dimensions = WorldGenSettings.withOverworld(
                dimensionTypes,
                DimensionType.defaultDimensions(registryAccess, seed),
                flatSource
        );
        WorldGenSettings worldGenSettings = new WorldGenSettings(seed, false, false, dimensions);
        mc.createLevel(worldName, settings, registryAccess, worldGenSettings);
    }

    public static void openCreativeInventory(Minecraft mc, boolean searchTab) {
        CreativeModeInventoryScreen screen = new CreativeModeInventoryScreen(mc.player);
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
                    m.invoke(screen, CreativeModeTab.TAB_SEARCH);
                    return;
                }
            }
            LOG.warn("Could not find selectTab(CreativeModeTab) on CreativeModeInventoryScreen");
        } catch (Throwable t) {
            LOG.warn("Could not invoke selectTab reflectively: {}", t.getMessage());
        }
    }

    public static void runServerCommand(MinecraftServer server, CommandSourceStack source, String cmd) {
        server.getCommands().performCommand(source, cmd);
    }

    public static String getItemKey(Item item) {
        return Registry.ITEM.getKey(item).toString();
    }

    public static String getBlockKey(Block block) {
        return Registry.BLOCK.getKey(block).toString();
    }

    public static BlockState parseBlockState(ServerLevel level, String spec) throws Exception {
        return new BlockStateParser(new StringReader(spec), false).parse(false).getState();
    }

    public static ItemStack parseItemStack(ServerLevel level, SceneSpec.ItemEntrySpec entry) throws Exception {
        String raw = entry.item;
        if (entry.components != null && !entry.components.isBlank()) {
            raw = raw + entry.components;
        }
        ItemParser parser = new ItemParser(new StringReader(raw), false).parse();
        ItemStack stack = new ItemStack(parser.getItem(), Math.max(1, entry.count));
        if (parser.getNbt() != null) {
            stack.setTag(parser.getNbt());
        }
        return stack;
    }

    public static StructureTemplate loadStructureTemplate(ServerLevel level, CompoundTag tag) {
        StructureTemplate template = new StructureTemplate();
        template.load(tag);
        return template;
    }

    public static Optional<StructureTemplate> getStructureTemplate(ServerLevel level, String id) {
        return level.getStructureManager().get(new ResourceLocation(id));
    }

    public static int widgetX(AbstractWidget w) {
        return w.x;
    }

    public static int widgetY(AbstractWidget w) {
        return w.y;
    }

    public static boolean isWidgetFocused(AbstractWidget w) {
        return w.isFocused();
    }

    public static void setEditBoxFocused(EditBox box, boolean focused) {
        box.setFocus(focused);
    }

    public static void useItem(Minecraft mc, InteractionHand hand) {
        mc.gameMode.useItem(mc.player, mc.level, hand);
    }

    public static void useItemOn(Minecraft mc, InteractionHand hand, BlockHitResult hit) {
        mc.gameMode.useItemOn(mc.player, mc.level, hand, hit);
    }
}
