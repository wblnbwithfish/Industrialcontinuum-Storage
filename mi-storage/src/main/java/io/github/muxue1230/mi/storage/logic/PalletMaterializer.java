package io.github.muxue1230.mi.storage.logic;

import io.github.muxue1230.mi.storage.data.PalletRecord;
import net.minecraft.world.item.ItemStack;

/**
 * 把一条 {@link PalletRecord} 物化成可以掉落的物品堆。
 *
 * <p>托盘物品的实体（{@code PalletItem}）在 neoforge 模块，而 {@link RackLogic} 属于
 * vanilla-only 的逻辑模块，两边不能互相引用 —— 所以这里留一个窄接口，
 * 由 {@code MiStorageNeoForge} 在 {@code MiStorage.init()} 之前注入实现
 * （实现就是 {@code PalletItem.withPallet(...)}）。</p>
 *
 * <p>逻辑模块里没有注入实现时会退化成「物品 + 数量」的普通堆（见
 * {@link RackLogic#materialize}），这条路径只给纯逻辑单测用。</p>
 */
@FunctionalInterface
public interface PalletMaterializer {
    /** 返回带托盘 UUID 组件的物品堆；实现方保证非空。 */
    ItemStack filled(PalletRecord record);
}
