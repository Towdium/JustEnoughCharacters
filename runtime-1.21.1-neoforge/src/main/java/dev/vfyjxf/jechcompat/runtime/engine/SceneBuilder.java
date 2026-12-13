package dev.vfyjxf.jechcompat.runtime.engine;

import com.mojang.brigadier.StringReader;
import dev.vfyjxf.jechcompat.api.spec.SceneSpec;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/** Constructs complex in-game test scenes (e.g. AE2 networks, multiblocks, pre-filled drives, player aim). */
public final class SceneBuilder {

    private static final Logger LOG = LoggerFactory.getLogger("jech-compat");

    private SceneBuilder() {}

    public static void buildScene(MinecraftServer server, SceneSpec scene, Path runDir) throws Exception {
        if (scene == null) return;
        ServerLevel level = server.overworld();
        BlockPos origin = originOf(scene);

        // 1. Clear working area if requested
        if (scene.clearBox != null) {
            fillBox(level, origin, scene.clearBox.from, scene.clearBox.to, Blocks.AIR.defaultBlockState());
        }

        // 2. Apply fills
        for (SceneSpec.FillSpec fill : scene.fills) {
            BlockState state = parseBlockState(level, fill.block);
            fillBox(level, origin, fill.from, fill.to, state);
        }

        // 3. Load optional structure templates
        for (SceneSpec.StructureSpec st : scene.structures) {
            placeStructure(level, origin, st, runDir);
        }

        // 4. Place individual blocks with optional BlockEntity SNBT
        for (SceneSpec.BlockPlacementSpec bp : scene.blocks) {
            BlockPos pos = offset(origin, bp.pos);
            BlockState state = parseBlockState(level, bp.block);
            level.setBlock(pos, state, Block.UPDATE_ALL);
            if (bp.nbt != null && !bp.nbt.isBlank()) {
                mergeBlockEntityNbt(level, pos, bp.nbt);
            }
        }

        // 5. Apply post-placement BlockEntity NBT merges
        for (SceneSpec.BlockDataMergeSpec merge : scene.blockDataMerges) {
            mergeBlockEntityNbt(level, offset(origin, merge.pos), merge.snbt);
        }

        // 6. Populate pre-settle containers and NeoForge IItemHandler blocks (e.g. AE2 ME Chest cell slot / ME Drive)
        for (SceneSpec.ContainerFillSpec cf : scene.containers) {
            if (!cf.afterSettle) {
                fillContainer(level, offset(origin, cf.pos), cf);
            }
        }

        // 7. Position and equip player first so @s / ${player} setup commands target the online player
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        if (!players.isEmpty() && scene.player != null) {
            setupPlayer(server, level, players.get(0), origin, scene.player);
        }

        // 8. Execute pre-settle setup commands with ${ox}/${oy}/${oz}/${player} expansion
        runSetupCommands(server, origin, scene.commands);
    }

    /** Populates containers marked afterSettle=true and runs post_settle_commands once networks have initialized. */
    public static void fillPostSettleContainers(MinecraftServer server, SceneSpec scene) throws Exception {
        if (scene == null) return;
        ServerLevel level = server.overworld();
        BlockPos origin = originOf(scene);
        if (scene.containers != null) {
            for (SceneSpec.ContainerFillSpec cf : scene.containers) {
                if (cf.afterSettle) {
                    fillContainer(level, offset(origin, cf.pos), cf);
                }
            }
        }
        runSetupCommands(server, origin, scene.postSettleCommands);
    }

    private static void runSetupCommands(MinecraftServer server, BlockPos origin, List<String> commands) {
        if (commands == null || commands.isEmpty()) return;
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        String playerName = !players.isEmpty() ? players.get(0).getGameProfile().getName() : "@p";
        CommandSourceStack source = !players.isEmpty()
                ? players.get(0).createCommandSourceStack().withPermission(4).withSuppressedOutput()
                : server.createCommandSourceStack().withSuppressedOutput();
        for (String rawCmd : commands) {
            if (rawCmd == null || rawCmd.isBlank()) continue;
            String expanded = rawCmd
                    .replace("${ox}", String.valueOf(origin.getX()))
                    .replace("${oy}", String.valueOf(origin.getY()))
                    .replace("${oz}", String.valueOf(origin.getZ()))
                    .replace("${player}", playerName);
            LOG.info("Running scene setup command: /{}", expanded);
            server.getCommands().performPrefixedCommand(source, expanded);
        }
    }

    public static boolean evaluateReadyChecks(MinecraftServer server, SceneSpec scene) {
        if (scene == null || scene.readyChecks == null || scene.readyChecks.isEmpty()) {
            return true;
        }
        ServerLevel level = server.overworld();
        BlockPos origin = originOf(scene);
        for (SceneSpec.ReadyCheckSpec check : scene.readyChecks) {
            String type = check.type == null ? "" : check.type.toLowerCase();
            BlockPos pos = offset(origin, check.pos);
            switch (type) {
                case "block_entity_exists" -> {
                    if (level.getBlockEntity(pos) == null) return false;
                }
                case "block_nbt_contains" -> {
                    BlockEntity be = level.getBlockEntity(pos);
                    if (be == null) return false;
                    CompoundTag tag = be.saveWithFullMetadata(level.registryAccess());
                    if (check.expected != null && !tag.toString().contains(check.expected)) {
                        return false;
                    }
                }
                case "block_id_is" -> {
                    ResourceLocation id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock());
                    if (check.expected != null && !id.toString().equals(check.expected)) {
                        return false;
                    }
                }
                default -> {
                    // wait_ticks handled by runner timer
                }
            }
        }
        return true;
    }

    public static BlockPos originOf(SceneSpec scene) {
        if (scene != null && scene.origin != null && scene.origin.length >= 3) {
            return new BlockPos(scene.origin[0], scene.origin[1], scene.origin[2]);
        }
        return new BlockPos(0, -60, 0);
    }

    public static BlockPos offset(BlockPos origin, int[] rel) {
        if (rel == null || rel.length < 3) return origin;
        return origin.offset(rel[0], rel[1], rel[2]);
    }

    private static BlockState parseBlockState(ServerLevel level, String spec) throws Exception {
        var lookup = level.registryAccess().lookupOrThrow(Registries.BLOCK);
        BlockStateParser.BlockResult res = BlockStateParser.parseForBlock(lookup, new StringReader(spec), false);
        return res.blockState();
    }

    private static ItemStack parseItemStack(ServerLevel level, SceneSpec.ItemEntrySpec entry) throws Exception {
        String raw = entry.item;
        if (entry.components != null && !entry.components.isBlank()) {
            raw = raw + entry.components;
        }
        ItemParser parser = new ItemParser(level.registryAccess());
        ItemParser.ItemResult parsed = parser.parse(new StringReader(raw));
        ItemStack stack = new ItemStack(parsed.item(), Math.max(1, entry.count));
        if (!parsed.components().isEmpty()) {
            stack.applyComponents(parsed.components());
        }
        return stack;
    }

    private static void fillBox(ServerLevel level, BlockPos origin, int[] from, int[] to, BlockState state) {
        BlockPos a = offset(origin, from);
        BlockPos b = offset(origin, to);
        int minX = Math.min(a.getX(), b.getX());
        int minY = Math.min(a.getY(), b.getY());
        int minZ = Math.min(a.getZ(), b.getZ());
        int maxX = Math.max(a.getX(), b.getX());
        int maxY = Math.max(a.getY(), b.getY());
        int maxZ = Math.max(a.getZ(), b.getZ());
        boolean clearingToAir = state.isAir();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (clearingToAir) {
                        level.removeBlockEntity(p);
                    }
                    level.setBlock(p, state, Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    private static void mergeBlockEntityNbt(ServerLevel level, BlockPos pos, String snbt) throws Exception {
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) {
            LOG.warn("No BlockEntity at {} for NBT merge", pos);
            return;
        }
        CompoundTag current = be.saveWithFullMetadata(level.registryAccess());
        CompoundTag delta = TagParser.parseTag(snbt);
        current.merge(delta);
        be.loadWithComponents(current, level.registryAccess());
        be.setChanged();
        BlockState state = level.getBlockState(pos);
        level.sendBlockUpdated(pos, state, state, Block.UPDATE_ALL);
    }

    private static void fillContainer(ServerLevel level, BlockPos pos, SceneSpec.ContainerFillSpec cf) throws Exception {
        Direction side = cf.side != null ? Direction.byName(cf.side.toLowerCase()) : null;
        IItemHandler itemHandler = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, side);
        BlockEntity be = level.getBlockEntity(pos);

        for (SceneSpec.ItemEntrySpec entry : cf.items) {
            ItemStack stack = parseItemStack(level, entry);
            if (itemHandler != null) {
                insertIntoItemHandler(itemHandler, stack, entry.slot);
            } else if (be instanceof Container container) {
                insertIntoVanillaContainer(container, stack, entry.slot);
            } else {
                LOG.warn("Block at {} exposes neither IItemHandler nor Container", pos);
            }
        }
        if (be != null) {
            be.setChanged();
            BlockState state = level.getBlockState(pos);
            level.sendBlockUpdated(pos, state, state, Block.UPDATE_ALL);
        }
    }

    private static void insertIntoItemHandler(IItemHandler handler, ItemStack stack, int slot) {
        if (slot >= 0 && slot < handler.getSlots()) {
            ItemStack rem = handler.insertItem(slot, stack, false);
            if (!rem.isEmpty()) {
                LOG.warn("IItemHandler slot {} rejected {}x {}", slot, rem.getCount(), rem.getHoverName().getString());
            }
            return;
        }
        ItemStack remaining = stack;
        for (int i = 0; i < handler.getSlots() && !remaining.isEmpty(); i++) {
            remaining = handler.insertItem(i, remaining, false);
        }
        if (!remaining.isEmpty()) {
            LOG.warn("IItemHandler could not accept {}x {}", remaining.getCount(), remaining.getHoverName().getString());
        }
    }

    private static void insertIntoVanillaContainer(Container container, ItemStack stack, int slot) {
        if (slot >= 0 && slot < container.getContainerSize()) {
            container.setItem(slot, stack);
            return;
        }
        for (int i = 0; i < container.getContainerSize(); i++) {
            if (container.getItem(i).isEmpty()) {
                container.setItem(i, stack);
                return;
            }
        }
    }

    private static void placeStructure(
            ServerLevel level,
            BlockPos origin,
            SceneSpec.StructureSpec st,
            Path runDir
    ) throws Exception {
        StructureTemplate template = null;
        if (st.nbtFile != null && !st.nbtFile.isBlank()) {
            Path file = Path.of(st.nbtFile);
            if (!file.isAbsolute() && runDir != null) {
                file = runDir.resolve(st.nbtFile);
            }
            if (Files.isRegularFile(file)) {
                CompoundTag tag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
                template = new StructureTemplate();
                template.load(level.registryAccess().lookupOrThrow(Registries.BLOCK), tag);
            }
        } else if (st.id != null && !st.id.isBlank()) {
            Optional<StructureTemplate> found = level.getStructureManager().get(ResourceLocation.parse(st.id));
            template = found.orElse(null);
        }
        if (template == null) {
            throw new IllegalStateException("Structure template not found: " + (st.nbtFile != null ? st.nbtFile : st.id));
        }
        StructurePlaceSettings settings = new StructurePlaceSettings()
                .setRotation(Rotation.valueOf(st.rotation != null ? st.rotation.toUpperCase() : "NONE"))
                .setMirror(Mirror.valueOf(st.mirror != null ? st.mirror.toUpperCase() : "NONE"));
        BlockPos pos = offset(origin, st.pos);
        template.placeInWorld(level, pos, pos, settings, level.getRandom(), Block.UPDATE_ALL);
    }

    private static void setupPlayer(
            MinecraftServer server,
            ServerLevel level,
            ServerPlayer player,
            BlockPos origin,
            SceneSpec.PlayerSetupSpec spec
    ) throws Exception {
        if (spec.gamemode != null) {
            GameType mode = GameType.byName(spec.gamemode.toLowerCase(), GameType.CREATIVE);
            player.setGameMode(mode);
        }
        double px = origin.getX() + (spec.pos != null && spec.pos.length >= 3 ? spec.pos[0] : 0.5);
        double py = origin.getY() + (spec.pos != null && spec.pos.length >= 3 ? spec.pos[1] : 0.0);
        double pz = origin.getZ() + (spec.pos != null && spec.pos.length >= 3 ? spec.pos[2] : 2.5);

        float yaw = spec.yaw != null ? spec.yaw : 0.0f;
        float pitch = spec.pitch != null ? spec.pitch : 0.0f;
        if (spec.lookAt != null && spec.lookAt.length >= 3) {
            double tx = origin.getX() + spec.lookAt[0];
            double ty = origin.getY() + spec.lookAt[1];
            double tz = origin.getZ() + spec.lookAt[2];
            double dx = tx - px;
            double dy = ty - (py + player.getEyeHeight());
            double dz = tz - pz;
            double horiz = Math.sqrt(dx * dx + dz * dz);
            yaw = (float) (Math.toDegrees(Math.atan2(-dx, dz)));
            pitch = (float) (Math.toDegrees(-Math.atan2(dy, horiz)));
        }
        player.teleportTo(level, px, py, pz, yaw, pitch);
        player.setYHeadRot(yaw);

        player.getInventory().clearContent();
        for (SceneSpec.ItemEntrySpec entry : spec.giveItems) {
            ItemStack stack = parseItemStack(level, entry);
            if (entry.slot >= 0 && entry.slot < player.getInventory().getContainerSize()) {
                player.getInventory().setItem(entry.slot, stack);
            } else {
                player.getInventory().add(stack);
            }
        }
        player.getInventory().selected = Math.max(0, Math.min(8, spec.hotbarSlot));
        player.inventoryMenu.broadcastChanges();
    }
}
