package io.github.wblnn.mistorage.neoforge;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * 本模组独立配置。
 *
 * <p>S1-1 的辊筒带**独立 config**，不复用 Core 的 {@code ports.*}：
 * 辊筒是「慢速档」单元级输送，速度低于 Core 物品级带的最低档，两者语义不同。</p>
 */
public final class MiStorageConfig {
    private MiStorageConfig() {}

    public static final ModConfigSpec SPEC;

    /** 每 tick 前进几格。0.05 = 20 tick 走一格（1 格/秒）。 */
    public static final ModConfigSpec.DoubleValue ROLLER_BLOCKS_PER_TICK;

    /** 存取口散件吞吐：每 tick 最多多少个（对偶 Core 的 ports.itemsPerTick，默认 64）。 */
    public static final ModConfigSpec.IntValue PORTS_ITEMS_PER_TICK;

    /** 存取口整托吞吐：每 tick 最多上架几托。 */
    public static final ModConfigSpec.IntValue PORTS_PALLETS_PER_TICK;

    /** 分拣器每 tick 前进几格。 */
    public static final ModConfigSpec.DoubleValue SORTER_BLOCKS_PER_TICK;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("roller");
        ROLLER_BLOCKS_PER_TICK = builder
                .comment("辊筒每 tick 前进的格数。0.05 = 1 格/秒（慢速档，低于 Core 物品级带最低档）")
                .defineInRange("blocksPerTick", 0.05D, 0.001D, 1.0D);
        builder.pop();
        builder.push("sorter");
        SORTER_BLOCKS_PER_TICK = builder
                .comment("分拣器每 tick 前进的格数。0.05 = 1 格/秒，与辊筒同档")
                .defineInRange("blocksPerTick", 0.05D, 0.001D, 1.0D);
        builder.pop();
        builder.push("ports");
        PORTS_ITEMS_PER_TICK = builder
                .comment("存取口散件吞吐（每 tick 个），默认 64")
                .defineInRange("itemsPerTick", 64, 1, 4096);
        PORTS_PALLETS_PER_TICK = builder
                .comment("存取口整托吞吐（每 tick 托），默认 1")
                .defineInRange("palletsPerTick", 1, 1, 64);
        builder.pop();
        SPEC = builder.build();
    }

    public static double sorterBlocksPerTick() {
        try {
            return SORTER_BLOCKS_PER_TICK.get();
        } catch (IllegalStateException notLoadedYet) {
            return 0.05D;
        }
    }

    public static double rollerBlocksPerTick() {
        try {
            return ROLLER_BLOCKS_PER_TICK.get();
        } catch (IllegalStateException notLoadedYet) {
            return 0.05D;
        }
    }

    public static int portsItemsPerTick() {
        try {
            return PORTS_ITEMS_PER_TICK.get();
        } catch (IllegalStateException notLoadedYet) {
            return 64;
        }
    }

    public static int portsPalletsPerTick() {
        try {
            return PORTS_PALLETS_PER_TICK.get();
        } catch (IllegalStateException notLoadedYet) {
            return 1;
        }
    }
}
