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

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("roller");
        ROLLER_BLOCKS_PER_TICK = builder
                .comment("辊筒每 tick 前进的格数。0.05 = 1 格/秒（慢速档，低于 Core 物品级带最低档）")
                .defineInRange("blocksPerTick", 0.05D, 0.001D, 1.0D);
        builder.pop();
        SPEC = builder.build();
    }

    public static double rollerBlocksPerTick() {
        try {
            return ROLLER_BLOCKS_PER_TICK.get();
        } catch (IllegalStateException notLoadedYet) {
            return 0.05D;
        }
    }
}
