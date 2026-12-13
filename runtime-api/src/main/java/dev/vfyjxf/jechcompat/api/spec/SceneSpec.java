package dev.vfyjxf.jechcompat.api.spec;

import java.util.ArrayList;
import java.util.List;

/** Declarative in-game world scene setup supporting multiblocks, AE2 networks, containers, and structures. */
public final class SceneSpec {
    public String preset;
    public String worldType = "superflat";
    public String gamemode = "creative";
    public int[] origin = new int[] {0, -60, 0};
    public BoxSpec clearBox;
    public List<FillSpec> fills = new ArrayList<>();
    public List<BlockPlacementSpec> blocks = new ArrayList<>();
    public List<StructureSpec> structures = new ArrayList<>();
    public List<ContainerFillSpec> containers = new ArrayList<>();
    public List<BlockDataMergeSpec> blockDataMerges = new ArrayList<>();
    public List<String> commands = new ArrayList<>();
    public List<String> postSettleCommands = new ArrayList<>();
    public PlayerSetupSpec player = new PlayerSetupSpec();
    public int settleTicks = 20;
    public List<ReadyCheckSpec> readyChecks = new ArrayList<>();

    public static final class BoxSpec {
        public int[] from = new int[] {-4, 0, -4};
        public int[] to = new int[] {4, 6, 4};
    }

    public static final class FillSpec {
        public int[] from = new int[] {0, 0, 0};
        public int[] to = new int[] {0, 0, 0};
        public String block;
    }

    public static final class BlockPlacementSpec {
        public int[] pos = new int[] {0, 0, 0};
        /** Supports full BlockState syntax such as "ae2:drive[facing=south]" or "minecraft:chest". */
        public String block;
        /** Optional SNBT merged into the placed BlockEntity after placement. */
        public String nbt;
    }

    public static final class StructureSpec {
        public String id;
        public String nbtFile;
        public int[] pos = new int[] {0, 0, 0};
        public String rotation = "NONE";
        public String mirror = "NONE";
    }

    public static final class ContainerFillSpec {
        public int[] pos = new int[] {0, 0, 0};
        public String side; // optional direction for IItemHandler capability lookup
        public boolean afterSettle = false; // run after settle_ticks (e.g. powered AE2/RS networks)
        public List<ItemEntrySpec> items = new ArrayList<>();
    }

    public static final class ItemEntrySpec {
        public int slot = -1; // -1 means auto-insert into first available slot
        public String item;
        public int count = 1;
        /** Optional 1.21.1 data components SNBT appended as item[components] for give/parse. */
        public String components;
    }

    public static final class BlockDataMergeSpec {
        public int[] pos = new int[] {0, 0, 0};
        public String snbt;
    }

    public static final class PlayerSetupSpec {
        public double[] pos = new double[] {0.5, 0.0, 2.5};
        /** Optional relative block coordinates the player should automatically aim at. */
        public double[] lookAt;
        public Float yaw;
        public Float pitch;
        public String gamemode = "creative";
        public int hotbarSlot = 0;
        public List<ItemEntrySpec> giveItems = new ArrayList<>();
    }

    public static final class ReadyCheckSpec {
        /** block_entity_exists | block_nbt_contains | block_id_is | wait_ticks */
        public String type;
        public int[] pos = new int[] {0, 0, 0};
        public String expected;
        public int ticks = 10;
        public int timeoutMs = 15_000;
    }
}
