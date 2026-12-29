package io.github.muxue1230.mi.storage.port;

import io.github.muxue1230.mi.api.inventory.InventoryView;
import io.github.muxue1230.mi.storage.data.McTestBase;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 统一整库宿主 {@link StorageHost} 的默认查询口径（free / kinds / countItem / view）。 */
class StorageHostTest extends McTestBase {

    /** 列表桩：每个元素视为一个库位，空堆视为空位。 */
    private static final class StubHost implements StorageHost {
        private final List<ItemStack> slots;

        StubHost(ItemStack... stacks) {
            this.slots = new ArrayList<>(List.of(stacks));
        }

        @Override
        public int slots() {
            return slots.size();
        }

        @Override
        public int occupied() {
            int n = 0;
            for (ItemStack stack : slots) {
                if (!stack.isEmpty()) {
                    n++;
                }
            }
            return n;
        }

        @Override
        public long totalCount() {
            long total = 0L;
            for (ItemStack stack : slots) {
                if (!stack.isEmpty()) {
                    total += stack.getCount();
                }
            }
            return total;
        }

        @Override
        public List<ItemStack> snapshot() {
            List<ItemStack> out = new ArrayList<>(slots.size());
            for (ItemStack stack : slots) {
                out.add(stack.isEmpty() ? ItemStack.EMPTY : stack.copy());
            }
            return out;
        }

        @Override
        public ItemStack insert(ItemStack stack, boolean simulate) {
            return stack;
        }

        @Override
        public ItemStack extract(Predicate<ItemStack> filter, int maxCount, boolean simulate) {
            return ItemStack.EMPTY;
        }

        @Override
        public int count(Predicate<ItemStack> filter) {
            int total = 0;
            for (ItemStack stack : slots) {
                if (!stack.isEmpty() && (filter == null || filter.test(stack.copy()))) {
                    total += stack.getCount();
                }
            }
            return total;
        }
    }

    @Test
    void defaultsSummarizeSlotsAndCounts() {
        StorageHost host = new StubHost(
                new ItemStack(Items.IRON_INGOT, 10),
                ItemStack.EMPTY,
                new ItemStack(Items.GOLD_INGOT, 5),
                new ItemStack(Items.IRON_INGOT, 3));
        assertEquals(4, host.slots());
        assertEquals(3, host.occupied());
        assertEquals(1, host.free());
        assertEquals(18L, host.totalCount());
        assertEquals(13L, host.countItem(Items.IRON_INGOT));
        assertEquals(5L, host.countItem(Items.GOLD_INGOT));
        assertEquals(0L, host.countItem(Items.DIAMOND));
        assertEquals(0L, host.countItem(null));
        assertEquals(2, host.kinds());

        List<ItemStack> snapshot = host.snapshot();
        assertEquals(4, snapshot.size());
        assertTrue(snapshot.get(1).isEmpty(), "空库位在快照里占位为 EMPTY");
    }

    @Test
    void viewListsOnlyOccupiedSlotsAndReturnsCopies() {
        StorageHost host = new StubHost(
                new ItemStack(Items.IRON_INGOT, 10),
                ItemStack.EMPTY,
                new ItemStack(Items.GOLD_INGOT, 5),
                new ItemStack(Items.IRON_INGOT, 3));
        InventoryView view = host.view();
        assertEquals(3, view.slots(), "视图槽数 = 占用库位数");
        assertTrue(view.get(0).is(Items.IRON_INGOT));
        assertEquals(10, view.get(0).getCount());
        assertTrue(view.get(1).is(Items.GOLD_INGOT));
        assertEquals(5, view.get(1).getCount());
        assertTrue(view.get(2).is(Items.IRON_INGOT));
        assertEquals(3, view.get(2).getCount());
        assertTrue(view.get(3).isEmpty(), "越界返回空");
        assertTrue(view.get(-1).isEmpty(), "负数越界返回空");

        view.get(0).shrink(10);
        assertEquals(10, view.get(0).getCount(), "get 返回副本，改副本不影响视图");
        assertEquals(10, host.snapshot().get(0).getCount(), "也不影响宿主快照");
    }

    @Test
    void emptyHostAndFreeNeverNegative() {
        StorageHost empty = new StubHost();
        assertEquals(0, empty.slots());
        assertEquals(0, empty.occupied());
        assertEquals(0, empty.free());
        assertEquals(0L, empty.totalCount());
        assertEquals(0, empty.kinds());
        assertEquals(0, empty.view().slots());

        StorageHost inconsistent = new StorageHost() {
            @Override public int slots() { return 1; }
            @Override public int occupied() { return 2; }
            @Override public long totalCount() { return 0L; }
            @Override public List<ItemStack> snapshot() { return List.of(ItemStack.EMPTY); }
            @Override public ItemStack insert(ItemStack stack, boolean simulate) { return stack; }
            @Override public ItemStack extract(Predicate<ItemStack> filter, int maxCount, boolean simulate) {
                return ItemStack.EMPTY;
            }
            @Override public int count(Predicate<ItemStack> filter) { return 0; }
        };
        assertEquals(0, inconsistent.free(), "空闲库位不会为负");
    }

    @Test
    void controlKeysReadInventoryUniformly() {
        StorageHost host = new StubHost(
                new ItemStack(Items.IRON_INGOT, 10),
                ItemStack.EMPTY,
                new ItemStack(Items.GOLD_INGOT, 5),
                new ItemStack(Items.IRON_INGOT, 3));
        assertEquals(4.0, StorageControl.read(host, "SLOTS"), 1e-9);
        assertEquals(3.0, StorageControl.read(host, "OCCUPIED"), 1e-9);
        assertEquals(1.0, StorageControl.read(host, "FREE"), 1e-9);
        assertEquals(18.0, StorageControl.read(host, "TOTAL"), 1e-9);
        assertEquals(2.0, StorageControl.read(host, "KINDS"), 1e-9);
        assertEquals(13.0, StorageControl.read(host, "COUNT:minecraft:iron_ingot"), 1e-9);
        assertEquals(13.0, StorageControl.read(host, "count:MINECRAFT:IRON_INGOT"), 1e-9, "键大小写不敏感");
        assertEquals(0.0, StorageControl.read(host, "COUNT:minecraft:unknown_item"), 1e-9);
        assertEquals(0.0, StorageControl.read(host, "NOPE"), 1e-9);
        assertEquals(0.0, StorageControl.read(null, "SLOTS"), 1e-9);
    }

    @Test
    void containerControlKeysReadUniformly() {
        net.minecraft.world.SimpleContainer container = new net.minecraft.world.SimpleContainer(4);
        container.setItem(0, new ItemStack(Items.IRON_INGOT, 10));
        container.setItem(2, new ItemStack(Items.GOLD_INGOT, 5));
        container.setItem(3, new ItemStack(Items.IRON_INGOT, 3));
        assertEquals(4.0, StorageControl.readContainer(container, "SLOTS"), 1e-9);
        assertEquals(3.0, StorageControl.readContainer(container, "OCCUPIED"), 1e-9);
        assertEquals(1.0, StorageControl.readContainer(container, "FREE"), 1e-9);
        assertEquals(18.0, StorageControl.readContainer(container, "TOTAL"), 1e-9);
        assertEquals(2.0, StorageControl.readContainer(container, "KINDS"), 1e-9);
        assertEquals(13.0, StorageControl.readContainer(container, "COUNT:minecraft:iron_ingot"), 1e-9);
        assertEquals(13.0, StorageControl.readContainer(container, "count:MINECRAFT:IRON_INGOT"), 1e-9,
                "容器读键大小写不敏感");
        assertEquals(0.0, StorageControl.readContainer(container, "COUNT:minecraft:unknown_item"), 1e-9);
        assertEquals(0.0, StorageControl.readContainer(container, "NOPE"), 1e-9);
        assertEquals(0.0, StorageControl.readContainer(null, "SLOTS"), 1e-9);
    }
}
