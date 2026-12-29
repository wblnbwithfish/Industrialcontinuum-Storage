package io.github.muxue1230.mi.storage.bulk;

import net.minecraft.world.item.Items;

/**
 * 原版散料的默认登记：让料仓开箱就能用。
 *
 * <p>细粉（糖、火药，粒度 ≥ 70）一装就结拱，需要振动器疏通；
 * 小麦湿度敏感（环境湿度 &gt; 60% 结拱）；沙/砾/土/黏土为普通散料。</p>
 */
public final class DefaultBulkMaterials {
    private DefaultBulkMaterials() {}

    public static void registerDefaults() {
        BulkMaterialRegistry.register(new BulkMaterial(Items.SAND, 4, 30, false));
        BulkMaterialRegistry.register(new BulkMaterial(Items.GRAVEL, 4, 10, false));
        BulkMaterialRegistry.register(new BulkMaterial(Items.DIRT, 4, 15, false));
        BulkMaterialRegistry.register(new BulkMaterial(Items.CLAY, 4, 25, false));
        BulkMaterialRegistry.register(new BulkMaterial(Items.WHEAT, 4, 20, true));
        BulkMaterialRegistry.register(new BulkMaterial(Items.SUGAR, 4, 80, false));
        BulkMaterialRegistry.register(new BulkMaterial(Items.GUNPOWDER, 4, 85, false));
    }
}
