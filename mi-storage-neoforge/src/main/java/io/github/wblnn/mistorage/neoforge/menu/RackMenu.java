package io.github.wblnn.mistorage.neoforge.menu;

import io.github.wblnn.mistorage.data.PalletRecord;
import io.github.wblnn.mistorage.data.PalletRegistry;
import io.github.wblnn.mistorage.data.RackStorage;
import io.github.wblnn.mistorage.neoforge.MiStorageBlocks;
import io.github.wblnn.mistorage.neoforge.MiStorageMenus;
import io.github.wblnn.mistorage.neoforge.pallet.PalletItem;
import io.github.wblnn.mistorage.neoforge.rack.RackControllerBlockEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 货架 GUI：**插入槽 + 占用分页网格**。
 *
 * <p>为什么不是「槽位绑库位」：interim 宿主容量 128，原版容器最多 6 行 54 槽，
 * 且只读网格没法点「空库位」。所以拆成两件事 ——</p>
 * <ul>
 *   <li><b>插入槽（idx 0）</b>：手持满托物品点它，顺库位序 {@code insertPallet}；
 *       成功消耗手上 1 个，架满则原样留在手上。</li>
 *   <li><b>占用网格（54 槽/页）</b>：只读，按库位升序稳定排列；
 *       点击 = {@code extractPallet(loc)}，满托物品给玩家；背包放不下则拒绝（不取出）。</li>
 * </ul>
 *
 * <p>冻结（{@link #setFrozen}）时插入与取出全拒，但网格视图照常显示内容。
 * 冻结信号目前是菜单级开关（默认 false），等 C1 的 {@code RackLogic.isFrozen()} 合并后接真实失效。</p>
 */
public class RackMenu extends AbstractStorageMenu {
    public static final int INSERT_SLOT = 0;
    public static final int GRID_COLS = 9;
    public static final int GRID_ROWS = 6;
    public static final int GRID_SLOTS = GRID_COLS * GRID_ROWS;
    public static final int GRID_START = 1;
    public static final int PLAYER_START = GRID_START + GRID_SLOTS;

    private static final int START_X = 8;
    private static final int INSERT_X = 8;
    private static final int INSERT_Y = 18;
    private static final int GRID_X = 26;
    private static final int GRID_Y = 18;

    private final RackControllerBlockEntity host;
    private final RackStorage storage;
    private final SlotHolder holder = new SlotHolder();
    private int page;
    private boolean frozen;

    /** 客户端/服务端同步的汇总数据：occupied / free / page / pageCount。 */
    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            int occupied = storage == null ? 0 : storage.index().occupied();
            int free = storage == null ? 0 : storage.index().free();
            return switch (index) {
                case 0 -> occupied;
                case 1 -> free;
                case 2 -> page;
                case 3 -> pageCount();
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
            // 只有 page 是客户端可写的（翻页按钮），其余由服务端算
            if (index == 2) {
                setPage(value);
            }
        }

        @Override
        public int getCount() {
            return 4;
        }
    };

    public RackMenu(int containerId, Inventory playerInventory, RackControllerBlockEntity host) {
        super(MiStorageMenus.RACK.get(), containerId, playerInventory, new HolderContainer());
        this.host = host;
        // 客户端没有 PalletRegistry（per-level SavedData 只在服务端），所以 storage 可能为 null。
        // 客户端只负责渲染：汇总走 ContainerData，网格内容同步留待 GUI 统一 pass。
        this.storage = host.getLevel() instanceof net.minecraft.server.level.ServerLevel serverLevel
                ? host.storage()
                : null;
        if (this.storage == null && !playerInventory.player.level().isClientSide) {
            throw new IllegalStateException("货架 GUI 需要服务端世界才能访问 RackStorage");
        }

        // idx 0：插入槽（只作视觉落点，实际逻辑在 clicked() 里）
        this.addSlot(new Slot(((HolderContainer) this.container), 0, INSERT_X, INSERT_Y));
        // idx 1..54：占用网格，只读
        for (int i = 0; i < GRID_SLOTS; i++) {
            int row = i / GRID_COLS;
            int col = i % GRID_COLS;
            this.addSlot(new ReadOnlySlot(i, GRID_X + col * SLOT_SIZE, GRID_Y + row * SLOT_SIZE));
        }
        this.addPlayerInventory(START_X, GRID_Y + GRID_ROWS * SLOT_SIZE + 14);
        this.addDataSlots(data);
    }

    public RackMenu(int containerId, Inventory playerInventory, FriendlyByteBuf buf) {
        this(containerId, playerInventory, resolve(playerInventory.player, buf));
    }

    private static RackControllerBlockEntity resolve(Player player, FriendlyByteBuf buf) {
        var pos = buf.readBlockPos();
        BlockEntity be = player.level().getBlockEntity(pos);
        if (be instanceof RackControllerBlockEntity host) {
            return host;
        }
        throw new IllegalStateException("货架控制器方块实体缺失: " + pos);
    }

    public RackControllerBlockEntity host() {
        return host;
    }

    public RackStorage storage() {
        return storage;
    }

    public int page() {
        return page;
    }

    public int pageCount() {
        if (storage == null) {
            return 1;
        }
        return Math.max(1, (storage.index().occupied() + GRID_SLOTS - 1) / GRID_SLOTS);
    }

    /** 翻页按钮 id：0 = 上一页，1 = 下一页。 */
    public static final int BUTTON_PREV = 0;
    public static final int BUTTON_NEXT = 1;

    /**
     * 翻页走 {@code handleInventoryButtonClick → clickMenuButton}：
     * 客户端按钮只发 id，服务端在这里改状态并广播，槽窗内容按 page 动态算。
     */
    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (frozen) {
            return false;
        }
        if (id == BUTTON_PREV) {
            setPage(page - 1);
            return true;
        }
        if (id == BUTTON_NEXT) {
            setPage(page + 1);
            return true;
        }
        return false;
    }

    /** 翻页；服务端与客户端都调这个，槽窗内容按 page 动态算所以不需要重建槽位。 */
    public void setPage(int value) {
        int clamped = Math.max(0, Math.min(value, pageCount() - 1));
        if (clamped != page) {
            page = clamped;
            // 槽窗内容由 gridView() 动态计算，这里只需让客户端重读数据槽
            this.broadcastChanges();
        }
    }

    public boolean isFrozen() {
        return frozen;
    }

    /** 测试用：直接设置「光标上的物品」，等价于玩家手拿着它。 */
    public void setCarriedForTest(ItemStack stack) {
        setCarried(stack);
    }

    // 屏幕读汇总用（ContainerData 的只读访问器；客户端侧拿到的就是同步过来的值）
    public int dataOccupied() { return data.get(0); }
    public int dataFree() { return data.get(1); }
    public int dataPage() { return data.get(2); }
    public int dataPageCount() { return data.get(3); }

    public void setFrozen(boolean value) {
        this.frozen = value;
        this.broadcastChanges();
    }

    // ---------------- 占用网格 ----------------

    /** 当前所有占用库位，按库位升序（稳定序）。客户端没有库存数据，返回空表。 */
    public List<Integer> occupiedLocs() {
        List<Integer> locs = new ArrayList<>();
        if (storage == null) {
            return locs;
        }
        for (int loc = 0; loc < storage.slots(); loc++) {
            if (storage.index().get(loc) != null) {
                locs.add(loc);
            }
        }
        return locs;
    }

    /** 第 {@code slotInPage} 个网格槽对应的库位；越界返回 -1。 */
    public int locAt(int slotInPage) {
        int index = page * GRID_SLOTS + slotInPage;
        List<Integer> locs = occupiedLocs();
        return index >= 0 && index < locs.size() ? locs.get(index) : -1;
    }

    private ItemStack palletStackAt(int slotInPage) {
        if (storage == null) {
            return ItemStack.EMPTY;
        }
        int loc = locAt(slotInPage);
        if (loc < 0) {
            return ItemStack.EMPTY;
        }
        UUID id = storage.index().get(loc);
        return id == null ? ItemStack.EMPTY : PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), id);
    }

    // ---------------- 交互 ----------------

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (frozen) {
            // 冻结：插入与取出全拒，视图照常可读
            return;
        }
        if (clickType != ClickType.PICKUP) {
            super.clicked(slotId, button, clickType, player);
            return;
        }

        if (slotId == INSERT_SLOT) {
            tryInsert(player);
            return;
        }

        if (slotId >= GRID_START && slotId < PLAYER_START) {
            tryExtract(player, slotId - GRID_START);
            return;
        }

        super.clicked(slotId, button, clickType, player);
    }

    /** 插入槽：手持满托物品 → 顺库位序插入，成功消耗 1 个，失败原样留在手上。 */
    private void tryInsert(Player player) {
        if (storage == null) {
            return;
        }
        ItemStack carried = getCarried();
        if (carried.isEmpty()) {
            return;
        }
        UUID id = PalletItem.palletId(carried);
        if (id == null) {
            return; // 不是满托物品，拒绝
        }
        PalletRecord record = PalletRegistry.get(serverLevel(player)).get(id);
        if (record == null) {
            return; // 登记簿里没有这一托
        }
        int loc = storage.insertPallet(record);
        if (loc < 0) {
            return; // 架满：留在原处
        }
        carried.shrink(1);
        if (carried.isEmpty()) {
            setCarried(ItemStack.EMPTY);
        }
        broadcastChanges();
    }

    /** 网格：取出该库位的整托，满托物品给玩家；背包放不下就拒绝（不取出）。 */
    private void tryExtract(Player player, int slotInPage) {
        if (storage == null) {
            return;
        }
        int loc = locAt(slotInPage);
        if (loc < 0) {
            return;
        }
        UUID id = storage.index().get(loc);
        if (id == null) {
            return;
        }
        ItemStack pallet = PalletItem.withPallet(MiStorageBlocks.PALLET_ITEM.get(), id);
        if (!giveToPlayer(player, pallet)) {
            return; // 无空位：拒绝
        }
        storage.extractPallet(loc);
        broadcastChanges();
    }

    private static boolean giveToPlayer(Player player, ItemStack pallet) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack slot = inv.getItem(i);
            if (slot.isEmpty()) {
                inv.setItem(i, pallet.copy());
                return true;
            }
            if (ItemStack.isSameItemSameComponents(slot, pallet)
                    && slot.getCount() < slot.getMaxStackSize()) {
                slot.grow(1);
                return true;
            }
        }
        return false;
    }

    private static net.minecraft.server.level.ServerLevel serverLevel(Player player) {
        if (player.level() instanceof net.minecraft.server.level.ServerLevel serverLevel) {
            return serverLevel;
        }
        throw new IllegalStateException("货架 GUI 只能在服务端操作");
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        // 一键搬运对「整托」语义没有意义，直接不处理
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }

    /** 只读网格槽：不接受放入、不参与原版搬运；点击在 {@link #clicked} 里处理。 */
    private final class ReadOnlySlot extends Slot {
        ReadOnlySlot(int index, int x, int y) {
            super(holder, index, x, y);
        }

        @Override
        public ItemStack getItem() {
            return palletStackAt(getContainerSlot());
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }

        @Override
        public void set(ItemStack stack) {
            // 只读
        }

        @Override
        public void setChanged() {
            // 只读
        }
    }

    /** 空的槽位容器：只读网格用，内容由 {@link #palletStackAt} 动态提供。 */
    private static final class SlotHolder implements net.minecraft.world.Container {
        @Override public int getContainerSize() { return GRID_SLOTS; }
        @Override public boolean isEmpty() { return true; }
        @Override public ItemStack getItem(int slot) { return ItemStack.EMPTY; }
        @Override public ItemStack removeItem(int slot, int amount) { return ItemStack.EMPTY; }
        @Override public ItemStack removeItemNoUpdate(int slot) { return ItemStack.EMPTY; }
        @Override public void setItem(int slot, ItemStack stack) { }
        @Override public void setChanged() { }
        @Override public boolean stillValid(Player player) { return true; }
        @Override public void clearContent() { }
    }

    /**
     * 基类要求构造器传一个 Container。插入槽只有一个位置，内容永远为空
     * （真正的放入逻辑在 {@code clicked()} 里直接读玩家手上的物品）。
     *
     * <p>容量故意报 {@link #GRID_SLOTS}：{@code AbstractStorageScreen.init()} 用
     * {@code (menu.storageSlots()+8)/9} 算面板高度，报 1 会让面板只有一行高，
     * 6 行网格会被切掉。报 54 正好把底板撑到能装下 6 行网格 + 玩家背包。</p>
     */
    private static final class HolderContainer implements net.minecraft.world.Container {
        @Override public int getContainerSize() { return GRID_SLOTS; }
        @Override public boolean isEmpty() { return true; }
        @Override public ItemStack getItem(int slot) { return ItemStack.EMPTY; }
        @Override public ItemStack removeItem(int slot, int amount) { return ItemStack.EMPTY; }
        @Override public ItemStack removeItemNoUpdate(int slot) { return ItemStack.EMPTY; }
        @Override public void setItem(int slot, ItemStack stack) { }
        @Override public void setChanged() { }
        @Override public boolean stillValid(Player player) { return true; }
        @Override public void clearContent() { }
    }
}
