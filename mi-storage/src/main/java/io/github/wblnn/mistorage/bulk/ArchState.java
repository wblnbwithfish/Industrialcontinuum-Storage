package io.github.wblnn.mistorage.bulk;

/**
 * 结拱状态机。
 *
 * <p>什么时候结拱：物料湿度敏感且环境湿度超阈值，或者物料太细（粒度 ≥ 阈值）。</p>
 *
 * <p><b>关键语义</b>：一旦结拱，{@link #update} 不会再自动解开 —— 必须靠
 * 振动器（{@link #vibrate()}）或人工疏通（{@link #clearManually()}）。
 * 否则「装了振动器也没意义」：下一次 update 又会把状态打回堵塞。</p>
 *
 * <p>堵塞期间 {@link #canDischarge()} 为 false；调用方据此不出料，
 * 但库存总量不动（守恒）。</p>
 */
public final class ArchState {
    /** 堵塞原因。 */
    public enum Cause {
        NONE,
        /** 湿度敏感物料 + 环境太潮。 */
        HUMIDITY,
        /** 粒度太细（粉料）。 */
        GRANULARITY
    }

    /** 湿度阈值（百分比，超过即算潮）。 */
    public static final int HUMIDITY_THRESHOLD = 60;
    /** 粒度阈值（0–100，达到即算细料）。 */
    public static final int GRANULARITY_THRESHOLD = 70;

    private Cause cause = Cause.NONE;

    /**
     * 按物料与环境更新堵塞态。
     *
     * @return true 表示当前处于堵塞
     */
    public boolean update(BulkMaterial material, int humidityPercent) {
        if (cause != Cause.NONE) {
            return true; // 已堵塞：只能振动器/人工清
        }
        if (material == null) {
            return false;
        }
        if (material.moistureSensitive() && humidityPercent > HUMIDITY_THRESHOLD) {
            cause = Cause.HUMIDITY;
            return true;
        }
        if (material.granularity() >= GRANULARITY_THRESHOLD) {
            cause = Cause.GRANULARITY;
            return true;
        }
        return false;
    }

    /** 振动器清除。 */
    public boolean vibrate() {
        return clear();
    }

    /** 人工疏通。 */
    public boolean clearManually() {
        return clear();
    }

    private boolean clear() {
        if (cause == Cause.NONE) {
            return false;
        }
        cause = Cause.NONE;
        return true;
    }

    public boolean jammed() {
        return cause != Cause.NONE;
    }

    /** 能不能出料（堵塞时不能）。 */
    public boolean canDischarge() {
        return cause == Cause.NONE;
    }

    public Cause cause() {
        return cause;
    }
}
