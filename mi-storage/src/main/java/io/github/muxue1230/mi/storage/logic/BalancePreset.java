package io.github.muxue1230.mi.storage.logic;

/**
 * 数值三档预设：原始（RAW）/ MI 平衡（BALANCED，默认）/ 自定义（CUSTOM）。
 *
 * <p>覆盖维度：容量（工业箱槽数、料仓容积、常压储罐容积）、吞吐（存取口散件/整托每 tick）、
 * 存取/输送速度（辊筒、分拣器每 tick 格数）、掉落限速（每 tick 堆数）、散料湿度环境、
 * 常压罐额定压力与低温储罐保冷额定功率（单位 W，即 J/s）。</p>
 *
 * <ul>
 *   <li><b>原始（raw）</b>：未做 MI 平衡折减的设计值 —— 辊筒/分拣器 0.1 格/tick、拆除掉落 16 堆/tick；</li>
 *   <li><b>MI 平衡（balanced，默认）</b>：物流速度与掉落限速折半（0.05 格/tick、8 堆/tick），
 *       对齐 Core 慢速档与服务器 tick 预算；容量与吞吐沿用设计终值；</li>
 *   <li><b>自定义（custom）</b>：忽略本表，全部读取 {@code MiStorageConfig} 的独立配置键
 *       （{@code crates.*} / {@code roller.*} / {@code sorter.*} / {@code ports.*} /
 *       {@code silo.*} / {@code yard.*} / {@code drops.*}）。</li>
 * </ul>
 *
 * <p>数值与 {@code tools/balance.json} 保持一致，由 {@code tools/balance_check.py} 校验。</p>
 */
public enum BalancePreset {
    RAW("raw", 54, 81, 108, 200, 64, 1, 0.1D, 0.1D, 16, 0, 0, 500, 1.2D, 1000, 1.0D, 500, 2.0D, 2000L),
    BALANCED("balanced", 54, 81, 108, 200, 64, 1, 0.05D, 0.05D, 8, 0, 0, 500, 1.2D, 1000, 1.0D, 500, 1.0D, 2000L),
    CUSTOM("custom", 54, 81, 108, 200, 64, 1, 0.05D, 0.05D, 8, 0, 0, 500, 1.2D, 1000, 1.0D, 500, 1.0D, 2000L);

    private final String id;
    private final int crateIronSlots;
    private final int crateSteelSlots;
    private final int crateStainlessSlots;
    private final int siloCapacityCubicMeters;
    private final int portsItemsPerTick;
    private final int portsPalletsPerTick;
    private final double rollerBlocksPerTick;
    private final double sorterBlocksPerTick;
    private final int dropsStacksPerTick;
    private final int siloHumidityPercent;
    private final int yardRainHumidityPercent;
    private final int atmTankCapacityCubicMeters;
    private final double atmTankMaxPressureBar;
    private final int gasHolderCapacityCubicMeters;
    private final double gasHolderPressureBar;
    private final int cryoTankCapacityCubicMeters;
    private final double cryoTankBoilOffPermillePerSecond;
    private final long cryoTankCoolingPowerWatts;

    BalancePreset(String id, int crateIronSlots, int crateSteelSlots, int crateStainlessSlots,
                  int siloCapacityCubicMeters, int portsItemsPerTick, int portsPalletsPerTick,
                  double rollerBlocksPerTick, double sorterBlocksPerTick, int dropsStacksPerTick,
                  int siloHumidityPercent, int yardRainHumidityPercent,
                  int atmTankCapacityCubicMeters, double atmTankMaxPressureBar,
                  int gasHolderCapacityCubicMeters, double gasHolderPressureBar,
                  int cryoTankCapacityCubicMeters, double cryoTankBoilOffPermillePerSecond,
                  long cryoTankCoolingPowerWatts) {
        this.id = id;
        this.crateIronSlots = crateIronSlots;
        this.crateSteelSlots = crateSteelSlots;
        this.crateStainlessSlots = crateStainlessSlots;
        this.siloCapacityCubicMeters = siloCapacityCubicMeters;
        this.portsItemsPerTick = portsItemsPerTick;
        this.portsPalletsPerTick = portsPalletsPerTick;
        this.rollerBlocksPerTick = rollerBlocksPerTick;
        this.sorterBlocksPerTick = sorterBlocksPerTick;
        this.dropsStacksPerTick = dropsStacksPerTick;
        this.siloHumidityPercent = siloHumidityPercent;
        this.yardRainHumidityPercent = yardRainHumidityPercent;
        this.atmTankCapacityCubicMeters = atmTankCapacityCubicMeters;
        this.atmTankMaxPressureBar = atmTankMaxPressureBar;
        this.gasHolderCapacityCubicMeters = gasHolderCapacityCubicMeters;
        this.gasHolderPressureBar = gasHolderPressureBar;
        this.cryoTankCapacityCubicMeters = cryoTankCapacityCubicMeters;
        this.cryoTankBoilOffPermillePerSecond = cryoTankBoilOffPermillePerSecond;
        this.cryoTankCoolingPowerWatts = cryoTankCoolingPowerWatts;
    }

    public String id() {
        return id;
    }

    /** CUSTOM 档：数值来自独立配置键，而不是本表。 */
    public boolean usesCustomConfig() {
        return this == CUSTOM;
    }

    public int crateIronSlots() {
        return crateIronSlots;
    }

    public int crateSteelSlots() {
        return crateSteelSlots;
    }

    public int crateStainlessSlots() {
        return crateStainlessSlots;
    }

    public int siloCapacityCubicMeters() {
        return siloCapacityCubicMeters;
    }

    public int portsItemsPerTick() {
        return portsItemsPerTick;
    }

    public int portsPalletsPerTick() {
        return portsPalletsPerTick;
    }

    public double rollerBlocksPerTick() {
        return rollerBlocksPerTick;
    }

    public double sorterBlocksPerTick() {
        return sorterBlocksPerTick;
    }

    public int dropsStacksPerTick() {
        return dropsStacksPerTick;
    }

    public int siloHumidityPercent() {
        return siloHumidityPercent;
    }

    public int yardRainHumidityPercent() {
        return yardRainHumidityPercent;
    }

    public int atmTankCapacityCubicMeters() {
        return atmTankCapacityCubicMeters;
    }

    public double atmTankMaxPressureBar() {
        return atmTankMaxPressureBar;
    }

    public int gasHolderCapacityCubicMeters() {
        return gasHolderCapacityCubicMeters;
    }

    public double gasHolderPressureBar() {
        return gasHolderPressureBar;
    }

    public int cryoTankCapacityCubicMeters() {
        return cryoTankCapacityCubicMeters;
    }

    public double cryoTankBoilOffPermillePerSecond() {
        return cryoTankBoilOffPermillePerSecond;
    }

    public long cryoTankCoolingPowerWatts() {
        return cryoTankCoolingPowerWatts;
    }

    /** 按配置字符串解析；未知值回退到 fallback。 */
    public static BalancePreset byId(String id, BalancePreset fallback) {
        if (id != null) {
            String normalized = id.trim().toLowerCase(java.util.Locale.ROOT);
            for (BalancePreset preset : values()) {
                if (preset.id.equals(normalized)) {
                    return preset;
                }
            }
        }
        return fallback == null ? BALANCED : fallback;
    }
}
