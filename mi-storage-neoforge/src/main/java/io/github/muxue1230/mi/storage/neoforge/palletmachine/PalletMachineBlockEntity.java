package io.github.muxue1230.mi.storage.neoforge.palletmachine;

import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.logic.PalletPacking;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.drop.QueuedDrops;
import io.github.muxue1230.mi.storage.neoforge.menu.PalletMachineMenu;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.UUID;

/**
 * 码垛机 / 拆垛机方块实体：16 个散件槽（0..15）+ 1 个托盘槽（16）。
 *
 * <p><b>码垛</b>：散件槽只收同一种标准 64 堆叠物品；凑满一托（16 堆 = 1024 个）且托盘槽空时，
 * 扣掉 1024 个散件并在 {@link PalletRegistry} 建一条托盘记录，托盘槽产出带 UUID 的整托物品。</p>
 *
 * <p><b>拆垛</b>：托盘槽收带 UUID 的整托（托盘/物料笼），每 tick 尽量把记录里的散件放进散件槽；
 * 记录清零后从登记簿移除，托盘槽原位换成空托物品（物品不丢）。</p>
 */
public class PalletMachineBlockEntity extends BaseContainerBlockEntity implements ControlPoint, DataPointProvider, Container {
    private static final String TAG_LABEL = "label";

    /** 散件槽数量。 */
    public static final int LOOSE_SLOTS = PalletPacking.PALLET_STACKS;
    /** 托盘槽索引。 */
    public static final int PALLET_SLOT = LOOSE_SLOTS;
    public static final int SLOT_COUNT = LOOSE_SLOTS + 1;

    private NonNullList<ItemStack> items = NonNullList.withSize(SLOT_COUNT, ItemStack.EMPTY);
    private boolean contentsDropped;
    private String label = "";

    public PalletMachineBlockEntity(BlockPos pos, BlockState state) {
        super(MiStorageBlockEntities.PALLET_MACHINE.get(), pos, state);
    }

    public PalletMachineMode mode() {
        return getBlockState().getBlock() instanceof PalletMachineBlock machine
                ? machine.mode() : PalletMachineMode.PALLETIZER;
    }

    private List<ItemStack> looseSlots() {
        return items.subList(0, LOOSE_SLOTS);
    }

    public ItemStack palletSlot() {
        return items.get(PALLET_SLOT);
    }

    // ---------------- Container ----------------

    @Override
    protected NonNullList<ItemStack> getItems() {
        return items;
    }

    @Override
    protected void setItems(NonNullList<ItemStack> value) {
        this.items = value;
    }

    @Override
    public int getContainerSize() {
        return SLOT_COUNT;
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack stack : items) {
            if (!stack.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return slot >= 0 && slot < items.size() ? items.get(slot) : ItemStack.EMPTY;
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack result = ContainerHelper.removeItem(items, slot, amount);
        if (!result.isEmpty()) {
            setChanged();
        }
        return result;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(items, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (slot < 0 || slot >= items.size()) {
            return;
        }
        items.set(slot, stack);
        int limit = slot == PALLET_SLOT ? 1 : Math.max(1, stack.getMaxStackSize());
        if (stack.getCount() > limit) {
            stack.setCount(limit);
        }
        setChanged();
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        if (mode() == PalletMachineMode.PALLETIZER) {
            if (slot >= LOOSE_SLOTS) {
                // 托盘槽：可预先放一个空托盘 / 空物料笼，装满后原位换成带 UUID 的整托；整托与散件都不收
                return stack.getItem() instanceof PalletItem && PalletItem.palletId(stack) == null;
            }
            if (stack.getItem() instanceof PalletItem || PalletItem.palletId(stack) != null) {
                return false; // 托盘/物料笼不是散件
            }
            if (!PalletPacking.isLooseStackable(stack)) {
                return false;
            }
            Item existing = PalletPacking.looseItem(looseSlots());
            return existing == null || existing == stack.getItem();
        }
        // 拆垛机：只有托盘槽可进，且必须是带 UUID 的整托（登记簿有记录）
        if (slot != PALLET_SLOT) {
            return false;
        }
        UUID id = PalletItem.palletId(stack);
        if (id == null) {
            return false;
        }
        if (getLevel() instanceof ServerLevel serverLevel) {
            return PalletRegistry.get(serverLevel).get(id) != null;
        }
        return true;
    }

    @Override
    public boolean stillValid(Player player) {
        return Container.stillValidBlockEntity(this, player);
    }

    @Override
    public void clearContent() {
        items = NonNullList.withSize(SLOT_COUNT, ItemStack.EMPTY);
        setChanged();
    }

    // ---------------- tick ----------------

    public void serverTick() {
        if (!(getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (mode() == PalletMachineMode.PALLETIZER) {
            tickPalletizer(level);
        } else {
            tickDepalletizer(level);
        }
    }

    private void tickPalletizer(ServerLevel level) {
        ItemStack palletSlot = items.get(PALLET_SLOT);
        boolean emptyContainer = !palletSlot.isEmpty() && palletSlot.getItem() instanceof PalletItem
                && PalletItem.palletId(palletSlot) == null;
        if (!palletSlot.isEmpty() && !emptyContainer) {
            return; // 已有整托，等玩家取走
        }
        List<ItemStack> loose = looseSlots();
        Item item = PalletPacking.looseItem(loose);
        if (item == null || PalletPacking.countOf(loose, item) < PalletPacking.PALLET_CAPACITY) {
            return;
        }
        int consumed = PalletPacking.consumeLoose(loose, item, PalletPacking.PALLET_CAPACITY);
        if (consumed != PalletPacking.PALLET_CAPACITY) {
            return;
        }
        PalletItem container = emptyContainer ? (PalletItem) palletSlot.getItem() : MiStorageBlocks.PALLET_ITEM.get();
        UUID id = PalletRegistry.get(level).create(item, PalletPacking.PALLET_CAPACITY, null,
                container, container.capacityStacks());
        items.set(PALLET_SLOT, PalletItem.withPallet(container, id));
        setChanged();
    }

    private void tickDepalletizer(ServerLevel level) {
        ItemStack pallet = items.get(PALLET_SLOT);
        if (pallet.isEmpty()) {
            return;
        }
        UUID id = PalletItem.palletId(pallet);
        if (id == null) {
            return;
        }
        PalletRegistry registry = PalletRegistry.get(level);
        PalletRecord record = registry.get(id);
        if (record == null) {
            return;
        }
        if (record.count() <= 0) {
            finishPallet(registry, id, pallet);
            return;
        }
        int moved = PalletPacking.distributeLoose(looseSlots(), record.item(), record.count());
        if (moved <= 0) {
            return;
        }
        int remaining = record.count() - moved;
        if (remaining <= 0) {
            finishPallet(registry, id, pallet);
        } else {
            registry.update(id, new PalletRecord(id, record.item(), remaining, record.label(), record.batch(),
                    record.container(), record.capacityStacks()));
            setChanged();
        }
    }

    /** 拆完：移除登记簿记录，托盘槽原位换成空托（物品保留，可被取出回收）。 */
    private void finishPallet(PalletRegistry registry, UUID id, ItemStack pallet) {
        registry.remove(id);
        items.set(PALLET_SLOT, new ItemStack(pallet.getItem()));
        setChanged();
    }

    // ---------------- 掉落 ----------------

    /** 标记内容已处理（创造模式破坏不掉内容时调用，避免 onRemove 兜底再掉）。 */
    public void markContentsDropped() {
        contentsDropped = true;
    }

    /** 掉落内容并打标记；返回是否真的掉过东西。服务端走分 tick 掉落队列（性能红线 7）。 */
    public boolean dropContents(net.minecraft.world.level.Level level, BlockPos pos) {
        if (contentsDropped) {
            return false;
        }
        contentsDropped = true;
        boolean any = false;
        for (int slot = 0; slot < getContainerSize(); slot++) {
            ItemStack stack = getItem(slot);
            if (!stack.isEmpty()) {
                if (level instanceof ServerLevel serverLevel) {
                    QueuedDrops.get(serverLevel).enqueue(pos, stack.copy());
                } else {
                    net.minecraft.world.level.block.Block.popResource(level, pos, stack.copy());
                }
                any = true;
            }
        }
        clearContent();
        return any;
    }

    // ---------------- 菜单 ----------------

    @Override
    protected Component getDefaultName() {
        return Component.translatable(getBlockState().getBlock().getDescriptionId());
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new PalletMachineMenu(containerId, playerInventory, this);
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory) {
        return new PalletMachineMenu(containerId, playerInventory, this);
    }

    // ---------------- ControlPoint / DataPointProvider ----------------

    /**
     * PLC 读控制点：{@code MODE}（0 码垛 / 1 拆垛）、{@code LOOSE}（散件总数）、{@code PALLET}（托盘槽占用），
     * 其余键走通用容器读键（SLOTS / OCCUPIED / FREE / TOTAL / KINDS / COUNT:&lt;item&gt;）。
     */
    @Override
    public double readControl(String key) {
        String name = key == null ? "" : key.toUpperCase(java.util.Locale.ROOT);
        switch (name) {
            case "MODE":
                return mode() == PalletMachineMode.PALLETIZER ? 0.0 : 1.0;
            case "LOOSE": {
                long loose = 0L;
                for (int i = 0; i < LOOSE_SLOTS; i++) {
                    loose += items.get(i).getCount();
                }
                return loose;
            }
            case "PALLET":
                return items.get(PALLET_SLOT).isEmpty() ? 0.0 : 1.0;
            default:
                return io.github.muxue1230.mi.storage.port.StorageControl.readContainer(this, key);
        }
    }

    @Override
    public String label() {
        return label;
    }

    @Override
    public void setLabel(String value) {
        this.label = value == null ? "" : value;
        setChanged();
    }

    /** 数据网络读数：模式、散件总数、托盘槽是否占用。 */
    @Override
    public void writeDataPoints(DataPointSink sink) {
        long loose = 0L;
        for (int i = 0; i < LOOSE_SLOTS; i++) {
            loose += items.get(i).getCount();
        }
        sink.put("mode", mode().name());
        sink.put("loose", loose);
        sink.put("pallet", !items.get(PALLET_SLOT).isEmpty());
    }

    // ---------------- 存读档 ----------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, items, registries);
        tag.putString(TAG_LABEL, label);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        items = NonNullList.withSize(SLOT_COUNT, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, registries);
        label = tag.getString(TAG_LABEL);
    }
}
