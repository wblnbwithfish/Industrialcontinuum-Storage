package io.github.muxue1230.mi.storage.port;

import io.github.muxue1230.mi.api.inventory.InventoryView;
import io.github.muxue1230.mi.api.port.ItemEndpoint;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 统一整库宿主：把立体仓库 / 料箱穿梭库 / 驶入式货架 / 料仓等整库设施收敛成同一组
 * 只读查询 + {@link ItemEndpoint} 读写能力，供 {@link StorageInventoryProvider}
 * 与 {@code mi_storage:loc_*} 指令族统一识别。
 *
 * <p>口径：</p>
 * <ul>
 *   <li>{@link #slots()} = 库位总数（散料仓按 1 个库位计）；</li>
 *   <li>{@link #occupied()} = 占用库位数；</li>
 *   <li>{@link #snapshot()} = 与库位索引一一对应的副本列表（空位为 {@link ItemStack#EMPTY}，
 *       长度 == {@link #slots()}）；</li>
 *   <li>写入/取出由实现类负责 {@code setChanged} 与存储事件，句柄层不再重复包装。</li>
 * </ul>
 */
public interface StorageHost extends ItemEndpoint {

    /** 库位总数。 */
    int slots();

    /** 占用库位数。 */
    int occupied();

    /** 库内物品总量（所有库位/散料存量之和）。 */
    long totalCount();

    /** 按库位索引顺序的库存快照副本（空位为 {@link ItemStack#EMPTY}，长度 == {@link #slots()}）。 */
    List<ItemStack> snapshot();

    /** 空闲库位数。 */
    default int free() {
        return Math.max(0, slots() - occupied());
    }

    /** 指定物品的库存总量。 */
    default long countItem(Item item) {
        if (item == null) {
            return 0L;
        }
        return count(stack -> !stack.isEmpty() && stack.is(item));
    }

    /**
     * 模拟模式下当前实际可取出的指定物品总量（默认先试算 1 件，堵塞/磨损等禁出状态返回 0）。
     */
    default long extractableCount(Item item) {
        if (item == null) {
            return 0L;
        }
        ItemStack probe = extract(stack -> stack.is(item), 1, true);
        return (probe == null || probe.isEmpty()) ? 0L : countItem(item);
    }

    /** 库内不同物品种类数（只统计非空库位）。 */
    default int kinds() {
        Set<Item> kinds = new HashSet<>();
        for (ItemStack stack : snapshot()) {
            if (!stack.isEmpty()) {
                kinds.add(stack.getItem());
            }
        }
        return kinds.size();
    }

    /**
     * 整库只读视图：只列非空库位（与 {@link StorageInventoryProvider} 的货架视图口径一致），
     * {@code get} 返回副本。
     */
    default InventoryView view() {
        List<ItemStack> stacks = new ArrayList<>();
        for (ItemStack stack : snapshot()) {
            if (!stack.isEmpty()) {
                stacks.add(stack.copy());
            }
        }
        return new SnapshotView(stacks);
    }

    /** 当前 tick 的快照；{@code get} 一律返回副本。 */
    final class SnapshotView implements InventoryView {
        private final List<ItemStack> stacks;

        SnapshotView(List<ItemStack> stacks) {
            this.stacks = stacks;
        }

        @Override
        public int slots() {
            return stacks.size();
        }

        @Override
        public ItemStack get(int slot) {
            if (slot < 0 || slot >= stacks.size()) {
                return ItemStack.EMPTY;
            }
            return stacks.get(slot).copy();
        }
    }
}
