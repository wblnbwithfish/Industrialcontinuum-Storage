package io.github.muxue1230.mi.storage.neoforge;

import io.github.muxue1230.mi.storage.MiStorageIds;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 创造模式物品栏：把本模组全部方块/物品（含标签、托盘、物料笼、叉车/AGV 生成物品）收进一个页签，
 * 否则创造模式里根本找不到这些方块（此前只有 {@code /give} 可得）。
 */
public final class MiStorageCreativeTab {
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MiStorageIds.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> STORAGE =
            TABS.register("storage", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.mi_storage.storage"))
                    .icon(() -> new ItemStack(MiStorageBlocks.CRATE_IRON.get()))
                    .displayItems((params, output) -> MiStorageBlocks.ITEMS.getEntries()
                            .forEach(item -> output.accept(item.get())))
                    .build());

    private MiStorageCreativeTab() {}
}
