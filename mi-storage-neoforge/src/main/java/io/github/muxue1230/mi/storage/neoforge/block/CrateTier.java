package io.github.muxue1230.mi.storage.neoforge.block;

import io.github.muxue1230.mi.storage.neoforge.MiStorageConfig;
import net.minecraft.util.StringRepresentable;

/** 工业箱三档：默认容量 54 / 81 / 108 槽（受数值三档预设 / custom 配置控制）。 */
public enum CrateTier implements StringRepresentable {
    IRON("iron"),
    STEEL("steel"),
    STAINLESS("stainless");

    private final String name;

    CrateTier(String name) {
        this.name = name;
    }

    public int slots() {
        return switch (this) {
            case IRON -> MiStorageConfig.crateIronSlots();
            case STEEL -> MiStorageConfig.crateSteelSlots();
            case STAINLESS -> MiStorageConfig.crateStainlessSlots();
        };
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
