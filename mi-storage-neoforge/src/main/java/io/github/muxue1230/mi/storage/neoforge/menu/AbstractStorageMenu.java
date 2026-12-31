package io.github.muxue1230.mi.storage.neoforge.menu;

import io.github.muxue1230.mi.api.storage.StorageEvent;
import io.github.muxue1230.mi.storage.port.StorageEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 仓储类 GUI 的公共基类：统一格位布局、玩家背包区与 quickMove 规则，供工业箱与后续货架/存取口复用。
 */
public abstract class AbstractStorageMenu extends AbstractContainerMenu {
    protected static final int SLOT_SIZE = 18;
    /** 仓储区一次最多显示的行数（6 行 = 54 槽，与双层箱同高）；更多行由界面滚动条查看。 */
    public static final int MAX_VISIBLE_ROWS = 6;
    /** 滚出可见区的容器槽放到的 y（屏幕外：不渲染、不可点）。 */
    public static final int HIDDEN_SLOT_Y = -9999;

    protected final Container container;
    protected final Inventory playerInventory;

    protected AbstractStorageMenu(@Nullable MenuType<?> type, int containerId, Inventory playerInventory, Container container) {
        super(type, containerId);
        this.playerInventory = playerInventory;
        this.container = container;
    }

    /**
     * 按 9 列网格铺容器槽位，返回占用行数。
     *
     * <p>1.21 原版 {@code Slot.mayPlace} 恒为 true（不查 {@code Container.canPlaceItem}），
     * 必须显式委托给容器的 {@code canPlaceItem}，否则工业箱锁定格 / 码垛机托盘槽与散件规则会被 GUI 绕过。</p>
     */
    protected void addStorageSlots(Container container, int count, int startX, int startY) {
        for (int index = 0; index < count; index++) {
            int row = index / 9;
            int col = index % 9;
            this.addSlot(createStorageSlot(index, startX + col * SLOT_SIZE, startY + row * SLOT_SIZE));
        }
    }

    /** 可选按槽位覆盖单格堆叠上限（默认 -1 表示沿用容器与物品默认上限）。 */
    protected int storageSlotMaxStackSize(int index) {
        return -1;
    }

    private Slot createStorageSlot(int index, int x, int y) {
        Container container = this.container;
        int customLimit = storageSlotMaxStackSize(index);
        Slot slot = new Slot(container, index, x, y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return container.canPlaceItem(this.getContainerSlot(), stack);
            }

            @Override
            public int getMaxStackSize() {
                return customLimit > 0 ? customLimit : super.getMaxStackSize();
            }

            @Override
            public int getMaxStackSize(ItemStack stack) {
                return customLimit > 0 ? Math.min(customLimit, Math.max(1, stack.getMaxStackSize()))
                        : super.getMaxStackSize(stack);
            }
        };
        // addSlot 会给 index 赋值；界面滚动重建槽位时手动补上（客户端点击按 slot.index 发槽号）
        slot.index = index;
        return slot;
    }

    /**
     * 界面滚动：按可见行重建容器槽位坐标（只替换 Slot 对象，索引与容器槽号不变，
     * 客户端槽位同步/点击包仍按原索引对应服务端）。仅界面调用，服务端槽位布局不动。
     */
    public void setStorageSlotLayout(int startX, int startY, int firstVisibleRow, int visibleRows) {
        int count = Math.min(storageSlots(), slots.size());
        for (int index = 0; index < count; index++) {
            int row = index / 9;
            int col = index % 9;
            int visibleRow = row - firstVisibleRow;
            int y = visibleRow >= 0 && visibleRow < visibleRows
                    ? startY + visibleRow * SLOT_SIZE
                    : HIDDEN_SLOT_Y;
            slots.set(index, createStorageSlot(index, startX + col * SLOT_SIZE, y));
        }
    }

    /** 玩家背包 + 快捷栏。 */
    protected void addPlayerInventory(int startX, int startY) {
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, col + row * 9 + 9, startX + col * SLOT_SIZE, startY + row * SLOT_SIZE));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInventory, col, startX + col * SLOT_SIZE, startY + 3 * SLOT_SIZE + 4));
        }
    }

    public int storageSlots() {
        return container.getContainerSize();
    }

    public Container container() {
        return container;
    }

    /** 记录容器当前内容（非空槽副本），供人工 GUI 操作前后比对。 */
    protected List<ItemStack> captureStorage() {
        List<ItemStack> stacks = new ArrayList<>();
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (!stack.isEmpty()) {
                stacks.add(stack.copy());
            }
        }
        return stacks;
    }

    /**
     * 人工 GUI 操作（点击 / Shift 搬运）后按容器净变化推存储事件：
     * 物品增加推 STORE、减少推 RETRIEVE，仓库坐标 = 容器方块实体坐标。
     * 客户端预测调用不推；数量按单堆上限由 {@link StorageEvents} 拆条。
     */
    protected void fireStorageDelta(Player player, List<ItemStack> before) {
        if (!(player.level() instanceof ServerLevel serverLevel) || !(container instanceof BlockEntity be)) {
            return;
        }
        List<ItemStack> keys = new ArrayList<>();
        List<Integer> beforeCounts = new ArrayList<>();
        List<Integer> afterCounts = new ArrayList<>();
        for (ItemStack stack : before) {
            int index = indexOfKey(keys, stack);
            if (index < 0) {
                keys.add(stack.copyWithCount(1));
                beforeCounts.add(stack.getCount());
                afterCounts.add(0);
            } else {
                beforeCounts.set(index, beforeCounts.get(index) + stack.getCount());
            }
        }
        for (ItemStack stack : captureStorage()) {
            int index = indexOfKey(keys, stack);
            if (index < 0) {
                keys.add(stack.copyWithCount(1));
                beforeCounts.add(0);
                afterCounts.add(stack.getCount());
            } else {
                afterCounts.set(index, afterCounts.get(index) + stack.getCount());
            }
        }
        for (int i = 0; i < keys.size(); i++) {
            int delta = afterCounts.get(i) - beforeCounts.get(i);
            if (delta > 0) {
                StorageEvents.fire(serverLevel, be.getBlockPos(), StorageEvent.Kind.STORE,
                        keys.get(i).copyWithCount(delta));
            } else if (delta < 0) {
                StorageEvents.fire(serverLevel, be.getBlockPos(), StorageEvent.Kind.RETRIEVE,
                        keys.get(i).copyWithCount(-delta));
            }
        }
    }

    private static int indexOfKey(List<ItemStack> keys, ItemStack stack) {
        for (int i = 0; i < keys.size(); i++) {
            if (ItemStack.isSameItemSameComponents(keys.get(i), stack)) {
                return i;
            }
        }
        return -1;
    }

    /** 容器槽 <-> 玩家背包 的通用搬运。 */
    protected ItemStack quickMove(Player player, int index, int storageSlotCount) {
        ItemStack copy = ItemStack.EMPTY;
        Slot slot = this.slots.get(index);
        if (slot != null && slot.hasItem()) {
            ItemStack stack = slot.getItem();
            copy = stack.copy();
            if (index < storageSlotCount) {
                if (!this.moveItemStackTo(stack, storageSlotCount, this.slots.size(), true)) {
                    return ItemStack.EMPTY;
                }
            } else if (!this.moveItemStackTo(stack, 0, storageSlotCount, false)) {
                return ItemStack.EMPTY;
            }
            if (stack.isEmpty()) {
                slot.setByPlayer(ItemStack.EMPTY);
            } else {
                slot.setChanged();
            }
        }
        return copy;
    }
}