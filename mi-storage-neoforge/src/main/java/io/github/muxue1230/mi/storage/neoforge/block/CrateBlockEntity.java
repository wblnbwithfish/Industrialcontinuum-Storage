package io.github.muxue1230.mi.storage.neoforge.block;

import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.port.PortRateLimit;
import io.github.muxue1230.mi.api.port.TokenBucket;
import io.github.muxue1230.mi.storage.data.WarehouseDirectory;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.MiStorageConfig;
import io.github.muxue1230.mi.storage.neoforge.drop.QueuedDrops;
import io.github.muxue1230.mi.storage.neoforge.menu.CrateMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 工业箱方块实体：内容 + 每槽单物品锁定格。
 *
 * <p>锁定格只接受被锁的那种物品；锁与内容一起存档，随方块掉落时清空。</p>
 */
public class CrateBlockEntity extends BaseContainerBlockEntity
        implements ControlPoint, DataPointProvider, WorldlyContainer, PortRateLimit.Limited {
    private NonNullList<ItemStack> items;
    private ResourceLocation[] locks;
    private final int[] faceSlots;
    private String label = "";
    /** 内容是否已经掉落过，避免 playerWillDestroy 与 onRemove 双掉。 */
    private boolean contentsDropped;
    /** 端口限速：吞吐复用 ports.itemsPerTick（默认 64/tick，与存取口同一口径）。 */
    private PortRateLimit limit = PortRateLimit.perTick(MiStorageConfig.portsItemsPerTick());
    private TokenBucket bucket = new TokenBucket(limit);

    public CrateBlockEntity(BlockPos pos, BlockState state) {
        super(MiStorageBlockEntities.CRATE.get(), pos, state);
        int size = slots();
        this.items = NonNullList.withSize(size, ItemStack.EMPTY);
        this.locks = new ResourceLocation[size];
        this.faceSlots = new int[size];
        for (int i = 0; i < size; i++) {
            this.faceSlots[i] = i;
        }
    }

    public CrateTier tier() {
        return getBlockState().getBlock() instanceof IndustrialCrateBlock crate ? crate.tier() : CrateTier.IRON;
    }

    public int slots() {
        return tier().slots();
    }

    // ---------------- 锁定格 ----------------

    public boolean isLocked(int slot) {
        return slot >= 0 && slot < locks.length && locks[slot] != null;
    }

    public Item lockedItem(int slot) {
        return isLocked(slot) ? BuiltInRegistries.ITEM.get(locks[slot]) : null;
    }

    public void setLock(int slot, Item item) {
        if (slot < 0 || slot >= locks.length) {
            return;
        }
        locks[slot] = item == null ? null : BuiltInRegistries.ITEM.getKey(item);
        setChanged();
        syncToClient();
    }

    /** 锁定格变化后通知客户端（更新包带完整存档标签，GUI 据此绘制锁定标记）。 */
    private void syncToClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    /** 把该槽锁成当前物品；已经锁了就解锁。 */
    public void toggleLock(int slot) {
        if (isLocked(slot)) {
            setLock(slot, null);
        } else if (!getItem(slot).isEmpty()) {
            setLock(slot, getItem(slot).getItem());
        }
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
        return items.size();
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
        int maxStack = Math.min(getMaxStackSize(), Math.max(1, stack.getMaxStackSize()));
        if (stack.getCount() > maxStack) {
            stack.setCount(maxStack);
        }
        setChanged();
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        if (isLocked(slot)) {
            return lockedItem(slot) == stack.getItem();
        }
        return true;
    }

    @Override
    public boolean stillValid(Player player) {
        return Container.stillValidBlockEntity(this, player);
    }

    @Override
    public void clearContent() {
        items = NonNullList.withSize(slots(), ItemStack.EMPTY);
        setChanged();
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return faceSlots;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
        return canPlaceItem(slot, stack);
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        return true;
    }

    @Override
    protected Component getDefaultName() {
        return Component.translatable(getBlockState().getBlock().getDescriptionId());
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new CrateMenu(containerId, playerInventory, this);
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory) {
        return new CrateMenu(containerId, playerInventory, this);
    }

    /** 标记内容已处理（创造模式破坏不掉内容时调用，避免 onRemove 兜底再掉）。 */
    public void markContentsDropped() {
        contentsDropped = true;
    }

    /** 掉落内容并打标记；返回是否真的掉过东西。服务端走分 tick 掉落队列（性能红线 7）。 */
    public boolean dropContents(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos) {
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
                    Block.popResource(level, pos, stack.copy());
                }
                any = true;
            }
        }
        clearContent();
        return any;
    }

    // ---------------- DataLabeled ----------------

    @Override
    public String label() {
        return label;
    }

    @Override
    public void setLabel(String value) {
        this.label = value == null ? "" : value;
        setChanged();
        syncDirectory();
    }

    /** 把工业箱登记到本维度的库位数据库（标签 → 坐标），供 LOC_* 指令按标签解析目标。 */
    private void syncDirectory() {
        if (isRemoved() || !(getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        WarehouseDirectory.get(serverLevel).register(worldPosition, label, slots());
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        syncDirectory();
    }

    // ---------------- PortRateLimit.Limited ----------------

    @Override
    public PortRateLimit rateLimit() {
        return limit;
    }

    @Override
    public TokenBucket bucket() {
        return bucket;
    }

    // ---------------- ControlPoint / DataPointProvider ----------------

    /** PLC 读控制点：SLOTS / OCCUPIED / FREE / TOTAL / KINDS / COUNT:&lt;item&gt;。 */
    @Override
    public double readControl(String key) {
        return io.github.muxue1230.mi.storage.port.StorageControl.readContainer(this, key);
    }

    /** 数据网络读数：槽位数 / 占用槽 / 空闲槽 / 物品总数 / 物品种类数。 */
    @Override
    public void writeDataPoints(DataPointSink sink) {
        int occupied = 0;
        long total = 0L;
        java.util.Set<net.minecraft.world.item.Item> kinds = new java.util.HashSet<>();
        for (ItemStack stack : items) {
            if (!stack.isEmpty()) {
                occupied++;
                total += stack.getCount();
                kinds.add(stack.getItem());
            }
        }
        sink.put("slots", (long) getContainerSize());
        sink.put("occupied", (long) occupied);
        sink.put("free", (long) (getContainerSize() - occupied));
        sink.put("total", total);
        sink.put("kinds", (long) kinds.size());
    }

    // ---------------- 存读档 ----------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, items, registries);
        tag.putString("Label", label);
        ListTag lockTag = new ListTag();
        for (int i = 0; i < locks.length; i++) {
            if (locks[i] != null) {
                CompoundTag entry = new CompoundTag();
                entry.putInt("Slot", i);
                entry.putString("Item", locks[i].toString());
                lockTag.add(entry);
            }
        }
        tag.put("Locks", lockTag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        int size = slots();
        items = NonNullList.withSize(size, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, registries);
        label = tag.getString("Label");
        locks = new ResourceLocation[size];
        ListTag lockTag = tag.getList("Locks", Tag.TAG_COMPOUND);
        for (int i = 0; i < lockTag.size(); i++) {
            CompoundTag entry = lockTag.getCompound(i);
            int slot = entry.getInt("Slot");
            if (slot >= 0 && slot < size) {
                locks[slot] = ResourceLocation.tryParse(entry.getString("Item"));
            }
        }
        syncDirectory();
    }

    // ---------------- 客户端同步（锁定格供 GUI 显示） ----------------

    @Override
    public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }
}