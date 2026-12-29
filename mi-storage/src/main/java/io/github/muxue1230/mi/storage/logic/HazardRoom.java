package io.github.muxue1230.mi.storage.logic;

import net.minecraft.nbt.CompoundTag;

/**
 * 危险品库（S3）的纯逻辑：围护封闭空间 + 危险品分类标记（供 Chemistry 等可选联动使用）。
 *
 * <p>成型由 {@link EnclosedZone} 洪水填充得出（≤16384 格）；分类 {@code hazardClass}
 * 为自由文本（默认 {@code "general"}），仅做去空白与非空约束。</p>
 */
public final class HazardRoom {
    public static final String DEFAULT_HAZARD_CLASS = "general";
    public static final int MAX_CLASS_LENGTH = 32;

    private EnclosedZone.Result zone;
    private String hazardClass = DEFAULT_HAZARD_CLASS;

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

    public String hazardClass() {
        return hazardClass;
    }

    public void setHazardClass(String value) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.isEmpty()) {
            hazardClass = DEFAULT_HAZARD_CLASS;
            return;
        }
        hazardClass = trimmed.length() > MAX_CLASS_LENGTH ? trimmed.substring(0, MAX_CLASS_LENGTH) : trimmed;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("hazard_class", hazardClass);
        return tag;
    }

    public void load(CompoundTag tag) {
        if (tag != null && tag.contains("hazard_class")) {
            setHazardClass(tag.getString("hazard_class"));
        }
    }
}
