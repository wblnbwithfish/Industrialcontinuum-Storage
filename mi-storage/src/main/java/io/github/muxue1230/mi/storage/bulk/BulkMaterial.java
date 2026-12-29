package io.github.muxue1230.mi.storage.bulk;

import io.github.muxue1230.mi.api.unit.FixedMath;
import net.minecraft.world.item.Item;

/**
 * 散料模型（S1 散料基座）：一种物品在容积仓储里的「堆 / m³」换算与结拱倾向。
 *
 * <p>默认 {@code 4} 堆/m³（设计稿：1 m³ = 4 堆）。体积一律用**千分之一 m³**（milli-m³）
 * 的整数定点表示，和 {@code Units} 的定点风格一致，避免浮点误差。</p>
 *
 * <p>乘除走 {@link FixedMath#mulDiv}：堆数 × 1000 这类中间值在极端数值下会溢出 long，
 * 它内部用更宽的中间量算，越界时饱和而不是回绕。</p>
 *
 * @param item                散料对应的物品
 * @param stacksPerCubicMeter 每 m³ 折合多少堆（默认 4）
 * @param granularity         粒度（0–100，越大越细、越容易结拱）
 * @param moistureSensitive   是否湿度敏感（受潮才结拱）
 */
public record BulkMaterial(Item item, int stacksPerCubicMeter, int granularity, boolean moistureSensitive) {
    /** 默认：1 m³ = 4 堆。 */
    public static final int DEFAULT_STACKS_PER_M3 = 4;
    /** milli-m³ 分母：1 m³ = 1000 milli-m³。 */
    public static final long MILLI_PER_M3 = 1000L;

    public BulkMaterial {
        if (item == null) {
            throw new IllegalArgumentException("item 不能为 null");
        }
        if (stacksPerCubicMeter <= 0) {
            throw new IllegalArgumentException("每 m³ 堆数必须为正: " + stacksPerCubicMeter);
        }
        if (granularity < 0 || granularity > 100) {
            throw new IllegalArgumentException("粒度必须在 0..100: " + granularity);
        }
    }

    /** 常用构造：默认 4 堆/m³、不敏感湿度、粒度 0。 */
    public static BulkMaterial simple(Item item) {
        return new BulkMaterial(item, DEFAULT_STACKS_PER_M3, 0, false);
    }

    /**
     * 体积（milli-m³）→ 堆数。
     *
     * <p>向下取整：装不满一堆的零头不算一堆。</p>
     */
    public long stacksForVolume(long volumeMilliM3) {
        if (volumeMilliM3 <= 0) {
            return 0L;
        }
        return FixedMath.mulDiv(volumeMilliM3, stacksPerCubicMeter, MILLI_PER_M3);
    }

    /** 堆数 → 体积（milli-m³，向下取整）。 */
    public long volumeForStacks(long stacks) {
        if (stacks <= 0) {
            return 0L;
        }
        return FixedMath.mulDiv(stacks, MILLI_PER_M3, stacksPerCubicMeter);
    }
}
