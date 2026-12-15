package dev.vfyjxf.jechcompat.runtime.engine;

import com.mojang.brigadier.StringReader;
import dev.vfyjxf.jechcompat.api.spec.SceneSpec;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.command.CommandSource;
import net.minecraft.command.arguments.BlockStateParser;
import net.minecraft.command.arguments.ItemParser;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompoundNBT;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.JsonToNBT;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.Direction;
import net.minecraft.util.Mirror;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameType;
import net.minecraft.world.gen.feature.template.PlacementSettings;
import net.minecraft.world.gen.feature.template.Template;
import net.minecraft.world.server.ServerWorld;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

public final class SceneBuilder {

    private static final Logger LOG = LogManager.getLogger("jech-compat");

    private SceneBuilder() {}

    public static void buildScene(MinecraftServer server, SceneSpec scene, Path runDir) throws Exception {
        if (scene == null) return;
        ServerWorld level = server.overworld();
        BlockPos origin = originOf(scene);

        if (scene.clearBox != null) {
            fillBox(level, origin, scene.clearBox.from, scene.clearBox.to, Blocks.AIR.defaultBlockState());
        }
        for (SceneSpec.FillSpec fill : scene.fills) {
            BlockState state = parseBlockState(fill.block);
            fillBox(level, origin, fill.from, fill.to, state);
        }
        for (SceneSpec.StructureSpec st : scene.structures) {
            placeStructure(level, origin, st, runDir);
        }
        for (SceneSpec.BlockPlacementSpec bp : scene.blocks) {
            BlockPos pos = offset(origin, bp.pos);
            BlockState state = parseBlockState(bp.block);
            level.setBlock(pos, state, 3);
            if (bp.nbt != null && !bp.nbt.trim().isEmpty()) {
                mergeBlockEntityNbt(level, pos, bp.nbt);
            }
        }
        for (SceneSpec.BlockDataMergeSpec merge : scene.blockDataMerges) {
            mergeBlockEntityNbt(level, offset(origin, merge.pos), merge.snbt);
        }
        for (SceneSpec.ContainerFillSpec cf : scene.containers) {
            if (!cf.afterSettle) {
                fillContainer(level, offset(origin, cf.pos), cf);
            }
        }
        List<ServerPlayerEntity> players = server.getPlayerList().getPlayers();
        if (!players.isEmpty() && scene.player != null) {
            setupPlayer(level, players.get(0), origin, scene.player);
        }
        runSetupCommands(server, origin, scene.commands);
    }

    public static void fillPostSettleContainers(MinecraftServer server, SceneSpec scene) throws Exception {
        if (scene == null) return;
        ServerWorld level = server.overworld();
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
        List<ServerPlayerEntity> players = server.getPlayerList().getPlayers();
        String playerName = !players.isEmpty() ? players.get(0).getGameProfile().getName() : "@p";
        CommandSource source = !players.isEmpty()
                ? players.get(0).createCommandSourceStack().withPermission(4).withSuppressedOutput()
                : server.createCommandSourceStack().withSuppressedOutput();
        for (String rawCmd : commands) {
            if (rawCmd == null || rawCmd.trim().isEmpty()) continue;
            String expanded = rawCmd
                    .replace("${ox}", String.valueOf(origin.getX()))
                    .replace("${oy}", String.valueOf(origin.getY()))
                    .replace("${oz}", String.valueOf(origin.getZ()))
                    .replace("${player}", playerName);
            LOG.info("Running scene setup command: /{}", expanded);
            server.getCommands().performCommand(source, expanded);
        }
    }

    public static boolean evaluateReadyChecks(MinecraftServer server, SceneSpec scene) {
        if (scene == null || scene.readyChecks == null || scene.readyChecks.isEmpty()) {
            return true;
        }
        ServerWorld level = server.overworld();
        BlockPos origin = originOf(scene);
        for (SceneSpec.ReadyCheckSpec check : scene.readyChecks) {
            String type = check.type == null ? "" : check.type.toLowerCase();
            BlockPos pos = offset(origin, check.pos);
            if ("block_entity_exists".equals(type)) {
                if (level.getBlockEntity(pos) == null) return false;
            } else if ("block_nbt_contains".equals(type)) {
                TileEntity be = level.getBlockEntity(pos);
                if (be == null) return false;
                CompoundNBT tag = be.save(new CompoundNBT());
                if (check.expected != null && !tag.toString().contains(check.expected)) return false;
            } else if ("block_id_is".equals(type)) {
                ResourceLocation key = ForgeRegistries.BLOCKS.getKey(level.getBlockState(pos).getBlock());
                String id = key != null ? key.toString() : "";
                if (check.expected != null && !id.equals(check.expected)) return false;
            }
        }
        return true;
    }

    public static BlockPos originOf(SceneSpec scene) {
        if (scene != null && scene.origin != null && scene.origin.length >= 3) {
            return new BlockPos(scene.origin[0], scene.origin[1], scene.origin[2]);
        }
        return new BlockPos(0, 4, 0);
    }

    public static BlockPos offset(BlockPos origin, int[] rel) {
        if (rel == null || rel.length < 3) return origin;
        return origin.offset(rel[0], rel[1], rel[2]);
    }

    private static BlockState parseBlockState(String spec) throws Exception {
        return new BlockStateParser(new StringReader(spec), false).parse(false).getState();
    }

    private static ItemStack parseItemStack(SceneSpec.ItemEntrySpec entry) throws Exception {
        String raw = entry.item;
        if (entry.components != null && !entry.components.trim().isEmpty()) {
            raw = raw + entry.components;
        }
        ItemParser parser = new ItemParser(new StringReader(raw), false).parse();
        ItemStack stack = new ItemStack(parser.getItem(), Math.max(1, entry.count));
        if (parser.getNbt() != null) {
            stack.setTag(parser.getNbt());
        }
        return stack;
    }

    private static void fillBox(ServerWorld level, BlockPos origin, int[] from, int[] to, BlockState state) {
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
                    level.setBlock(p, state, 2);
                }
            }
        }
    }

    private static void mergeBlockEntityNbt(ServerWorld level, BlockPos pos, String snbt) throws Exception {
        TileEntity be = level.getBlockEntity(pos);
        if (be == null) return;
        CompoundNBT current = be.save(new CompoundNBT());
        CompoundNBT delta = JsonToNBT.parseTag(snbt);
        current.merge(delta);
        BlockState state = level.getBlockState(pos);
        be.load(state, current);
        be.setChanged();
        level.sendBlockUpdated(pos, state, state, 3);
    }

    private static void fillContainer(ServerWorld level, BlockPos pos, SceneSpec.ContainerFillSpec cf) throws Exception {
        Direction side = cf.side != null ? Direction.byName(cf.side.toLowerCase()) : null;
        TileEntity be = level.getBlockEntity(pos);
        IItemHandler itemHandler = be != null
                ? be.getCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, side).orElse(null)
                : null;
        for (SceneSpec.ItemEntrySpec entry : cf.items) {
            ItemStack stack = parseItemStack(entry);
            if (itemHandler != null) {
                insertIntoItemHandler(itemHandler, stack, entry.slot);
            } else if (be instanceof IInventory) {
                insertIntoVanillaContainer((IInventory) be, stack, entry.slot);
            }
        }
        if (be != null) {
            be.setChanged();
            BlockState state = level.getBlockState(pos);
            level.sendBlockUpdated(pos, state, state, 3);
        }
    }

    private static void insertIntoItemHandler(IItemHandler handler, ItemStack stack, int slot) {
        if (slot >= 0 && slot < handler.getSlots()) {
            handler.insertItem(slot, stack, false);
            return;
        }
        ItemStack remaining = stack;
        for (int i = 0; i < handler.getSlots() && !remaining.isEmpty(); i++) {
            remaining = handler.insertItem(i, remaining, false);
        }
    }

    private static void insertIntoVanillaContainer(IInventory container, ItemStack stack, int slot) {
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

    private static void placeStructure(ServerWorld level, BlockPos origin, SceneSpec.StructureSpec st, Path runDir) throws Exception {
        Template template = null;
        if (st.nbtFile != null && !st.nbtFile.trim().isEmpty()) {
            Path file = Paths.get(st.nbtFile);
            if (!file.isAbsolute() && runDir != null) {
                file = runDir.resolve(st.nbtFile);
            }
            if (Files.isRegularFile(file)) {
                CompoundNBT tag = CompressedStreamTools.readCompressed(file.toFile());
                template = new Template();
                template.load(tag);
            }
        } else if (st.id != null && !st.id.trim().isEmpty()) {
            template = level.getStructureManager().get(new ResourceLocation(st.id));
        }
        if (template == null) {
            throw new IllegalStateException("Structure template not found: " + (st.nbtFile != null ? st.nbtFile : st.id));
        }
        PlacementSettings settings = new PlacementSettings()
                .setRotation(Rotation.valueOf(st.rotation != null ? st.rotation.toUpperCase() : "NONE"))
                .setMirror(Mirror.valueOf(st.mirror != null ? st.mirror.toUpperCase() : "NONE"));
        BlockPos pos = offset(origin, st.pos);
        template.placeInWorld(level, pos, settings, level.getRandom());
    }

    private static void setupPlayer(ServerWorld level, ServerPlayerEntity player, BlockPos origin, SceneSpec.PlayerSetupSpec spec) throws Exception {
        if (spec.gamemode != null) {
            GameType mode = GameType.byName(spec.gamemode.toLowerCase(), GameType.CREATIVE);
            player.setGameMode(mode);
        }
        double px = origin.getX() + (spec.pos != null && spec.pos.length >= 3 ? spec.pos[0] : 0.5);
        double py = origin.getY() + (spec.pos != null && spec.pos.length >= 3 ? spec.pos[1] : 0.0);
        double pz = origin.getZ() + (spec.pos != null && spec.pos.length >= 3 ? spec.pos[2] : 2.5);

        float yaw = spec.yaw != null ? spec.yaw.floatValue() : 0.0f;
        float pitch = spec.pitch != null ? spec.pitch.floatValue() : 0.0f;
        if (spec.lookAt != null && spec.lookAt.length >= 3) {
            double tx = origin.getX() + spec.lookAt[0];
            double ty = origin.getY() + spec.lookAt[1];
            double tz = origin.getZ() + spec.lookAt[2];
            double dx = tx - px;
            double dy = ty - (py + player.getEyeHeight());
            double dz = tz - pz;
            double horiz = Math.sqrt(dx * dx + dz * dz);
            yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            pitch = (float) Math.toDegrees(-Math.atan2(dy, horiz));
        }
        player.teleportTo(level, px, py, pz, yaw, pitch);
        player.setYHeadRot(yaw);

        player.inventory.clearContent();
        for (SceneSpec.ItemEntrySpec entry : spec.giveItems) {
            ItemStack stack = parseItemStack(entry);
            if (entry.slot >= 0 && entry.slot < player.inventory.getContainerSize()) {
                player.inventory.setItem(entry.slot, stack);
            } else {
                player.inventory.add(stack);
            }
        }
        player.inventory.selected = Math.max(0, Math.min(8, spec.hotbarSlot));
        player.inventoryMenu.broadcastChanges();
    }
}
