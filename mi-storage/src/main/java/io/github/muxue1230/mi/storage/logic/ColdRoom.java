package io.github.muxue1230.mi.storage.logic;

import net.minecraft.nbt.CompoundTag;

/**
 * 冷库（S3）的纯逻辑：围护封闭空间 + 目标温度维持 + 腐烂延缓系数。
 *
 * <ul>
 *   <li><b>成型</b>：由 {@link EnclosedZone} 洪水填充得到内部格数/体积；未成型时不成库；</li>
 *   <li><b>温度</b>：以 0.1°C 定点保存（{@code tenths}）；环境 20.0°C；目标温度夹在 -30.0–10.0°C，
 *       默认 -5.0°C；每 tick 向目标（成型）或环境（未成型）移动 0.1°C；</li>
 *   <li><b>腐烂延缓</b>：成型且库温 ≤ 4.0°C 时 {@code spoilFactor = 0.25}，否则 1.0
 *       （供 Food 等可选联动使用）。</li>
 * </ul>
 */
public final class ColdRoom {
    public static final int AMBIENT_TENTHS = 200;
    public static final int MIN_TARGET_TENTHS = -300;
    public static final int MAX_TARGET_TENTHS = 100;
    public static final int DEFAULT_TARGET_TENTHS = -50;
    public static final int SPOIL_THRESHOLD_TENTHS = 40;
    public static final double SPOIL_FACTOR_COLD = 0.25;
    public static final double SPOIL_FACTOR_NORMAL = 1.0;
    public static final int TEMP_STEP_TENTHS_PER_TICK = 1;

    private EnclosedZone.Result zone;
    private int targetTenths = DEFAULT_TARGET_TENTHS;
    private int currentTenths = AMBIENT_TENTHS;

    public boolean formed() {
        return zone != null;
    }

    public EnclosedZone.Result zone() {
        return zone;
    }

    public int cells() {
        return zone == null ? 0 : zone.cells();
    }

    public int volumeM3() {
        return zone == null ? 0 : zone.volumeM3();
    }

    public void setZone(EnclosedZone.Result zone) {
        this.zone = zone;
    }

    public int targetTenths() {
        return targetTenths;
    }

    public void setTargetTenths(int tenths) {
        this.targetTenths = Math.max(MIN_TARGET_TENTHS, Math.min(MAX_TARGET_TENTHS, tenths));
    }

    public void setTargetCelsius(double celsius) {
        setTargetTenths((int) Math.round(celsius * 10.0));
    }

    public double targetCelsius() {
        return targetTenths / 10.0;
    }

    public int currentTenths() {
        return currentTenths;
    }

    public double currentCelsius() {
        return currentTenths / 10.0;
    }

    /** 成型且库温 ≤ 4°C 时腐烂延缓（0.25），否则 1.0。 */
    public double spoilFactor() {
        return formed() && currentTenths <= SPOIL_THRESHOLD_TENTHS ? SPOIL_FACTOR_COLD : SPOIL_FACTOR_NORMAL;
    }

    /** 推进一 tick 温度变化，返回温度是否改变。 */
    public boolean tick() {
        int goal = formed() ? targetTenths : AMBIENT_TENTHS;
        int before = currentTenths;
        if (currentTenths < goal) {
            currentTenths = Math.min(goal, currentTenths + TEMP_STEP_TENTHS_PER_TICK);
        } else if (currentTenths > goal) {
            currentTenths = Math.max(goal, currentTenths - TEMP_STEP_TENTHS_PER_TICK);
        }
        return currentTenths != before;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("target", targetTenths);
        tag.putInt("current", currentTenths);
        return tag;
    }

    public void load(CompoundTag tag) {
        if (tag == null) {
            return;
        }
        if (tag.contains("target")) {
            setTargetTenths(tag.getInt("target"));
        }
        if (tag.contains("current")) {
            currentTenths = Math.max(-500, Math.min(500, tag.getInt("current")));
        }
    }
}
