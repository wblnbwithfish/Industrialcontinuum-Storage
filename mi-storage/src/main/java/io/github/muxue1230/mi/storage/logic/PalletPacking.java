package io.github.muxue1230.mi.storage.logic;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 码垛 / 拆垛的纯逻辑：散件槽与整托之间的数量换算与搬运。
 *
 * <p>托盘容量固定 16 堆 × 64 = 1024 个（与称重台 {@code PALLET_CAPACITY} 一致）；
 * 只收标准 64 堆叠的散件，一托一物。</p>
 */
public final class PalletPacking {
    /** 标准堆叠数。 */
    public static final int STACK_SIZE = 64;
    /** 一托的堆数。 */
    public static final int PALLET_STACKS = 16;
    /** 一托的容量（个）。 */
    public static final int PALLET_CAPACITY = PALLET_STACKS * STACK_SIZE;

    private PalletPacking() {}

    /** 散件是否可码垛：非空、标准 64 堆叠且不带自定义组件（防码垛拆垛静默剥离命名/NBT）。 */
    public static boolean isLooseStackable(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getMaxStackSize() == STACK_SIZE
                && stack.getComponentsPatch().isEmpty();
    }

    /** 槽位里第一个非空散件的物品种类；全空返回 null。 */
    @Nullable
    public static Item looseItem(List<ItemStack> slots) {
        for (ItemStack stack : slots) {
            if (!stack.isEmpty()) {
                return stack.getItem();
            }
        }
        return null;
    }

    /** 槽位里全部散件总数。 */
    public static long looseCount(List<ItemStack> slots) {
        long total = 0L;
        for (ItemStack stack : slots) {
            if (!stack.isEmpty()) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /** 槽位里指定散料的数量。 */
    public static long countOf(List<ItemStack> slots, Item item) {
        long total = 0L;
        for (ItemStack stack : slots) {
            if (!stack.isEmpty() && stack.getItem() == item) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /** 是否够一整托。 */
    public static boolean isFullPallet(long count) {
        return count >= PALLET_CAPACITY;
    }

    /**
     * 从散件槽扣除指定散料（从前往后，只扣该物品），返回实际扣除数。
     * 空槽会被置为 {@link ItemStack#EMPTY}。
     */
    public static int consumeLoose(List<ItemStack> slots, Item item, int amount) {
        int remaining = Math.max(0, amount);
        int consumed = 0;
        for (int i = 0; i < slots.size() && remaining > 0; i++) {
            ItemStack stack = slots.get(i);
            if (stack.isEmpty() || stack.getItem() != item) {
                continue;
            }
            int take = Math.min(remaining, stack.getCount());
            stack.shrink(take);
            remaining -= take;
            consumed += take;
            if (stack.isEmpty()) {
                slots.set(i, ItemStack.EMPTY);
            }
        }
        return consumed;
    }

    /**
     * 拆垛：把 {@code item × amount} 尽量放进散件槽 —— 先补同类未满堆，再填空槽。
     * 每槽不超过该物品的最大堆叠数。
     *
     * @return 实际放入槽位的数量（剩余仍留在托盘记录里）
     */
    public static int distributeLoose(List<ItemStack> slots, Item item, int amount) {
        int remaining = Math.max(0, amount);
        if (item == null || remaining == 0) {
            return 0;
        }
        int maxStack = Math.max(1, new ItemStack(item).getMaxStackSize());
        int moved = 0;
        // 先补同类未满堆
        for (int i = 0; i < slots.size() && remaining > 0; i++) {
            ItemStack stack = slots.get(i);
            if (stack.isEmpty() || stack.getItem() != item) {
                continue;
            }
            int room = maxStack - stack.getCount();
            if (room <= 0) {
                continue;
            }
            int add = Math.min(room, remaining);
            stack.grow(add);
            remaining -= add;
            moved += add;
        }
        // 再填空槽
        for (int i = 0; i < slots.size() && remaining > 0; i++) {
            if (!slots.get(i).isEmpty()) {
                continue;
            }
            int add = Math.min(maxStack, remaining);
            slots.set(i, new ItemStack(item, add));
            remaining -= add;
            moved += add;
        }
        return moved;
    }
}
