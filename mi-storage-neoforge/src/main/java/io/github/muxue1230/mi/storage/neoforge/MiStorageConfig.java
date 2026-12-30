package io.github.muxue1230.mi.storage.neoforge;

import io.github.muxue1230.mi.storage.logic.BalancePreset;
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

    /** 料仓容积（m³），默认 3×3×6 ≈ 200 m³。 */
    public static final ModConfigSpec.IntValue SILO_CAPACITY_CUBIC_METERS;

    /** 料仓环境湿度（%），默认 0（干燥）；> 60 时湿度敏感散料结拱。 */
    public static final ModConfigSpec.IntValue SILO_HUMIDITY_PERCENT;

    /** 堆场雨淋湿度（%），默认 0 = 关闭；> 60 时露天的湿度敏感散料受潮结块。 */
    public static final ModConfigSpec.IntValue YARD_RAIN_HUMIDITY_PERCENT;

    /** 拆除掉落每 tick 最多生成几堆（对齐 Core drops.stacksPerTick 默认 8）。 */
    public static final ModConfigSpec.IntValue DROPS_STACKS_PER_TICK;

    /** 常压储罐容积（m³），范围 100–3000，默认 500。 */
    public static final ModConfigSpec.IntValue ATM_TANK_CAPACITY_CUBIC_METERS;

    /** 常压储罐额定压力（bar），默认 1.2；来料压力超过即拒收并记超压。 */
    public static final ModConfigSpec.DoubleValue ATM_TANK_MAX_PRESSURE_BAR;

    /** 气柜容积（m³），范围 500–5000，默认 1000。 */
    public static final ModConfigSpec.IntValue GAS_HOLDER_CAPACITY_CUBIC_METERS;

    /** 气柜恒定设定压力（bar），默认 1.0；来气低于设定压力拒收，柜内恒压输出。 */
    public static final ModConfigSpec.DoubleValue GAS_HOLDER_PRESSURE_BAR;

    /** 低温储罐容积（m³），范围 200–2000，默认 500。 */
    public static final ModConfigSpec.IntValue CRYO_TANK_CAPACITY_CUBIC_METERS;

    /** 低温储罐蒸发损耗率（‰/秒），默认 1.0；每 tick 按存量比例蒸发。 */
    public static final ModConfigSpec.DoubleValue CRYO_TANK_BOIL_OFF_PERMILLE_PER_SECOND;

    /** 低温储罐主动保冷额定功率（W，即 J/s），默认 2000（LV 2 kW = 100 J/tick）；0 关闭主动保冷。 */
    public static final ModConfigSpec.LongValue CRYO_TANK_COOLING_POWER_WATTS;

    /** 数值三档预设：raw（原始）/ balanced（MI 平衡，默认）/ custom（自定义，读下列独立键）。 */
    public static final ModConfigSpec.ConfigValue<String> BALANCE_PRESET;

    /** 工业箱三档槽数（仅 custom 档生效）。 */
    public static final ModConfigSpec.IntValue CRATE_IRON_SLOTS;
    public static final ModConfigSpec.IntValue CRATE_STEEL_SLOTS;
    public static final ModConfigSpec.IntValue CRATE_STAINLESS_SLOTS;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("balance");
        BALANCE_PRESET = builder
                .comment("数值三档预设：raw（原始）/ balanced（MI 平衡，默认）/ custom（自定义）",
                        "raw/balanced 用内置数值表（与 tools/balance.json 一致）；custom 时下面各独立配置键生效")
                .define("preset", "balanced");
        builder.pop();
        builder.push("crates");
        CRATE_IRON_SLOTS = builder
                .comment("铁工业箱槽数（仅 balance.preset=custom 生效），默认 54")
                .defineInRange("ironSlots", 54, 1, 256);
        CRATE_STEEL_SLOTS = builder
                .comment("钢工业箱槽数（仅 balance.preset=custom 生效），默认 81")
                .defineInRange("steelSlots", 81, 1, 256);
        CRATE_STAINLESS_SLOTS = builder
                .comment("不锈钢工业箱槽数（仅 balance.preset=custom 生效），默认 108")
                .defineInRange("stainlessSlots", 108, 1, 256);
        builder.pop();
        builder.push("silo");
        SILO_CAPACITY_CUBIC_METERS = builder
                .comment("料仓容积（m³），默认 200（3×3×6 的近似值）；容量堆数 = 容积 × 每 m³ 堆数")
                .defineInRange("capacityCubicMeters", 200, 1, 100000);
        SILO_HUMIDITY_PERCENT = builder
                .comment("料仓环境湿度（%），默认 0；超过 60 时湿度敏感散料会结拱，需振动器疏通")
                .defineInRange("humidityPercent", 0, 0, 100);
        builder.pop();
        builder.push("yard");
        YARD_RAIN_HUMIDITY_PERCENT = builder
                .comment("散料堆场雨淋湿度（%），默认 0 = 关闭；开启并 > 60 时，露天的湿度敏感散料（如小麦）"
                        + "受潮结块无法出料，遮雨或停雨后自动晾干恢复")
                .defineInRange("rainHumidityPercent", 0, 0, 100);
        builder.pop();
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
        builder.push("drops");
        DROPS_STACKS_PER_TICK = builder
                .comment("拆除货架等库存时每 tick 最多生成几堆掉落物（防掉落风暴卡顿），默认 8")
                .defineInRange("stacksPerTick", 8, 1, 256);
        builder.pop();
        builder.push("atm_tank");
        ATM_TANK_CAPACITY_CUBIC_METERS = builder
                .comment("常压储罐容积（m³），范围 100–3000，默认 500；容量 mB = 容积 × 1000")
                .defineInRange("capacityCubicMeters", 500, 100, 3000);
        ATM_TANK_MAX_PRESSURE_BAR = builder
                .comment("常压储罐额定压力（bar），默认 1.2；来料压力超过额定值拒收并记一次超压")
                .defineInRange("maxPressureBar", 1.2D, 0.5D, 10.0D);
        builder.pop();
        builder.push("gas_holder");
        GAS_HOLDER_CAPACITY_CUBIC_METERS = builder
                .comment("气柜容积（m³），范围 500–5000，默认 1000；容量 mB = 容积 × 1000")
                .defineInRange("capacityCubicMeters", 1000, 500, 5000);
        GAS_HOLDER_PRESSURE_BAR = builder
                .comment("气柜恒定设定压力（bar），默认 1.0；来气压力低于设定值拒收，柜内/输出恒压")
                .defineInRange("pressureBar", 1.0D, 0.5D, 5.0D);
        builder.pop();
        builder.push("cryo_tank");
        CRYO_TANK_CAPACITY_CUBIC_METERS = builder
                .comment("低温储罐容积（m³），范围 200–2000，默认 500；容量 mB = 容积 × 1000")
                .defineInRange("capacityCubicMeters", 500, 200, 2000);
        CRYO_TANK_BOIL_OFF_PERMILLE_PER_SECOND = builder
                .comment("低温储罐蒸发损耗率（‰/秒），默认 1.0；每 tick 按存量比例蒸发，存量计入 BOILED_OFF")
                .defineInRange("boilOffPermillePerSecond", 1.0D, 0.0D, 100.0D);
        CRYO_TANK_COOLING_POWER_WATTS = builder
                .comment("低温储罐主动保冷额定功率（W，即 J/s），默认 2000（LV 2 kW = 100 J/tick）；0 关闭主动保冷")
                .defineInRange("coolingPowerWatts", 2000L, 0L, 1_000_000L);
        builder.pop();
        SPEC = builder.build();
    }

    public static BalancePreset balancePreset() {
        try {
            return BalancePreset.byId(BALANCE_PRESET.get(), BalancePreset.BALANCED);
        } catch (IllegalStateException notLoadedYet) {
            return BalancePreset.BALANCED;
        }
    }

    private static int customInt(ModConfigSpec.IntValue value, int fallback) {
        try {
            return value.get();
        } catch (IllegalStateException notLoadedYet) {
            return fallback;
        }
    }

    private static long customLong(ModConfigSpec.LongValue value, long fallback) {
        try {
            return value.get();
        } catch (IllegalStateException notLoadedYet) {
            return fallback;
        }
    }

    private static double customDouble(ModConfigSpec.DoubleValue value, double fallback) {
        try {
            return value.get();
        } catch (IllegalStateException notLoadedYet) {
            return fallback;
        }
    }

    public static double sorterBlocksPerTick() {
        BalancePreset preset = balancePreset();
        return preset.usesCustomConfig()
                ? customDouble(SORTER_BLOCKS_PER_TICK, preset.sorterBlocksPerTick())
                : preset.sorterBlocksPerTick();
    }

    public static double rollerBlocksPerTick() {
        BalancePreset preset = balancePreset();
        return preset.usesCustomConfig()
                ? customDouble(ROLLER_BLOCKS_PER_TICK, preset.rollerBlocksPerTick())
                : preset.rollerBlocksPerTick();
    }

    public static int portsItemsPerTick() {
        BalancePreset preset = balancePreset();
        return preset.usesCustomConfig()
                ? customInt(PORTS_ITEMS_PER_TICK, preset.portsItemsPerTick())
                : preset.portsItemsPerTick();
    }

    public static int portsPalletsPerTick() {
        BalancePreset preset = balancePreset();
        return preset.usesCustomConfig()
                ? customInt(PORTS_PALLETS_PER_TICK, preset.portsPalletsPerTick())
                : preset.portsPalletsPerTick();
    }

    public static int siloCapacityCubicMeters() {
        BalancePreset preset = balancePreset();
        return preset.usesCustomConfig()
                ? customInt(SILO_CAPACITY_CUBIC_METERS, preset.siloCapacityCubicMeters())
                : preset.siloCapacityCubicMeters();
    }

    public static int siloHumidityPercent() {
        BalancePreset preset = balancePreset();
        return preset.usesCustomConfig()
                ? customInt(SILO_HUMIDITY_PERCENT, preset.siloHumidityPercent())
                : preset.siloHumidityPercent();
    }

    public static int yardRainHumidityPercent() {
        BalancePreset preset = balancePreset();
        return preset.usesCustomConfig()
                ? customInt(YARD_RAIN_HUMIDITY_PERCENT, preset.yardRainHumidityPercent())
                : preset.yardRainHumidityPercent();
    }

    public static int dropsStacksPerTick() {
        BalancePreset preset = balancePreset();
        return preset.usesCustomConfig()
                ? customInt(DROPS_STACKS_PER_TICK, preset.dropsStacksPerTick())
                : preset.dropsStacksPerTick();
    }

    public static int atmTankCapacityCubicMeters() {
        BalancePreset preset = balancePreset();
        return preset.usesCustomConfig()
                ? customInt(ATM_TANK_CAPACITY_CUBIC_METERS, preset.atmTankCapacityCubicMeters())
                : preset.atmTankCapacityCubicMeters();
    }

    public static double atmTankMaxPressureBar() {
        BalancePreset preset = balancePreset();
        return preset.usesCustomConfig()
                ? customDouble(ATM_TANK_MAX_PRESSURE_BAR, preset.atmTankMaxPressureBar())
                : preset.atmTankMaxPressureBar();
    }

    public static int gasHolderCapacityCubicMeters() {
        BalancePreset preset = balancePreset();
        return preset.usesCustomConfig()
                ? customInt(GAS_HOLDER_CAPACITY_CUBIC_METERS, preset.gasHolderCapacityCubicMeters())
                : preset.gasHolderCapacityCubicMeters();
    }

    public static double gasHolderPressureBar() {
        BalancePreset preset = balancePreset();
        return preset.usesCustomConfig()
                ? customDouble(GAS_HOLDER_PRESSURE_BAR, preset.gasHolderPressureBar())
                : preset.gasHolderPressureBar();
    }

    public static int cryoTankCapacityCubicMeters() {
        BalancePreset preset = balancePreset();
        return preset.usesCustomConfig()
                ? customInt(CRYO_TANK_CAPACITY_CUBIC_METERS, preset.cryoTankCapacityCubicMeters())
                : preset.cryoTankCapacityCubicMeters();
    }

    public static double cryoTankBoilOffPermillePerSecond() {
        BalancePreset preset = balancePreset();
        return preset.usesCustomConfig()
                ? customDouble(CRYO_TANK_BOIL_OFF_PERMILLE_PER_SECOND, preset.cryoTankBoilOffPermillePerSecond())
                : preset.cryoTankBoilOffPermillePerSecond();
    }

    public static long cryoTankCoolingPowerWatts() {
        BalancePreset preset = balancePreset();
        return preset.usesCustomConfig()
                ? customLong(CRYO_TANK_COOLING_POWER_WATTS, preset.cryoTankCoolingPowerWatts())
                : preset.cryoTankCoolingPowerWatts();
    }

    public static int crateIronSlots() {
        BalancePreset preset = balancePreset();
        return preset.usesCustomConfig()
                ? customInt(CRATE_IRON_SLOTS, preset.crateIronSlots())
                : preset.crateIronSlots();
    }

    public static int crateSteelSlots() {
        BalancePreset preset = balancePreset();
        return preset.usesCustomConfig()
                ? customInt(CRATE_STEEL_SLOTS, preset.crateSteelSlots())
                : preset.crateSteelSlots();
    }

    public static int crateStainlessSlots() {
        BalancePreset preset = balancePreset();
        return preset.usesCustomConfig()
                ? customInt(CRATE_STAINLESS_SLOTS, preset.crateStainlessSlots())
                : preset.crateStainlessSlots();
    }
}
