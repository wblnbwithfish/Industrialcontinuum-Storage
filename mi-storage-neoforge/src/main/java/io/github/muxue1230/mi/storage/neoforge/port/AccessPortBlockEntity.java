package io.github.muxue1230.mi.storage.neoforge.port;

import io.github.muxue1230.mi.storage.port.StorageEvents;
import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.port.ItemEndpoint;
import io.github.muxue1230.mi.api.port.PortRateLimit;
import io.github.muxue1230.mi.api.port.TokenBucket;
import io.github.muxue1230.mi.api.storage.StorageEvent;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.MiStorageConfig;
import io.github.muxue1230.mi.storage.port.RackHost;
import io.github.muxue1230.mi.storage.port.RackInventoryHandle;
import io.github.muxue1230.mi.storage.port.StorageHost;
import io.github.muxue1230.mi.storage.port.StorageInventoryProvider;
import io.github.muxue1230.mi.api.inventory.InventoryHandle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/**
 * 存取口方块实体：**无自有缓冲**，{@code insert}/{@code extract} 直接转发到邻接宿主的
 * {@code RackStorage}。
 *
 * <p>接线方式（本轮）= <b>邻接拉取</b>：放置 / 邻接变化 / 读档后打脏标记，
 * 第一个 tick 扫六个邻接方块：货架控制器（{@link RackHost}）优先取
 * {@link RackInventoryHandle}；其余实现 {@link StorageHost} 的整库宿主（立体仓库 /
 * 料箱穿梭库 / 驶入式货架 / 料仓 / 堆场标桩等）经 {@link StorageInventoryProvider} 取整库句柄；
 * 宿主消失则解绑。</p>
 *
 * <p>{@link #setHandle} / {@link #clearHandle} 是留给 C1「推送接线」的注入口：
 * 等 Core 补了「端口 → 控制器」查询 API，由结构逻辑主动把 handle 推过来，
 * 那时邻接拉取退化成兜底。</p>
 *
 * <p><b>未绑定 = 关闭</b>：{@code insert} 整份拒绝、{@code extract} 返回空。</p>
 */
public class AccessPortBlockEntity extends BlockEntity
        implements ItemEndpoint, PortRateLimit.Limited, ControlPoint, DataPointProvider {

    private static final String TAG_LABEL = "label";

    /** 每 tick 吞吐上限：读 {@link MiStorageConfig}（由 balance.json 生成，balanced 默认 64）。 */
    private PortRateLimit limit = PortRateLimit.perTick(MiStorageConfig.portsItemsPerTick());
    private TokenBucket bucket = new TokenBucket(limit);
    /** 整托节流：每 tick 最多 1 托上架。 */
    private PortRateLimit palletLimit = PortRateLimit.perTick(MiStorageConfig.portsPalletsPerTick());
    private TokenBucket palletBucket = new TokenBucket(palletLimit);

    @Nullable
    private InventoryHandle handle;
    /** 邻接拉取到的宿主坐标（推存储事件用）；注入句柄时为 null。 */
    @Nullable
    private BlockPos boundPos;
    /** 需要重新扫邻接。放置/邻接变化/读档都会打这个标记。 */
    private boolean bindingDirty = true;
    /** 上次扫邻接遇到未加载区块且尚未找到宿主：按指数退避重试（20→40→…→400 tick 封顶），避免跨区块永久失联。 */
    private boolean awaitingChunks;
    private int retryDelay = 10;
    private long nextRetryTick;
    private String label = "";

    public AccessPortBlockEntity(BlockPos pos, BlockState state) {
        super(MiStorageBlockEntities.ACCESS_PORT.get(), pos, state);
    }

    // ---------------- 接线 ----------------

    /** C1 推送接线的注入口。 */
    public void setHandle(@Nullable InventoryHandle handle) {
        this.handle = handle;
        this.boundPos = null;
        this.bindingDirty = false;
        this.awaitingChunks = false;
        this.retryDelay = 10;
        setChanged();
    }

    public void clearHandle() {
        setHandle(null);
    }

    public boolean bound() {
        return handle != null;
    }

    @Nullable
    public InventoryHandle handle() {
        return handle;
    }

    public void markBindingDirty() {
        this.bindingDirty = true;
    }

    /** 服务端每 tick：脏了就重扫邻接；跨区块未加载则按退避重试。 */
    public void serverTick() {
        if (bindingDirty) {
            bindingDirty = false;
            refreshBinding();
            return;
        }
        if (awaitingChunks && getLevel() instanceof ServerLevel serverLevel
                && serverLevel.getGameTime() >= nextRetryTick) {
            refreshBinding();
        }
    }

    private void refreshBinding() {
        if (!(getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        InventoryHandle found = null;
        BlockPos foundPos = null;
        boolean sawUnloaded = false;
        // 货架控制器优先（整托/填托快路径）；亦支持经 Core StructureApi 从多方块成员反查已成型 RackLogic
        for (Direction side : Direction.values()) {
            BlockPos neighbourPos = worldPosition.relative(side);
            if (!serverLevel.isLoaded(neighbourPos)) {
                sawUnloaded = true;
                continue;
            }
            BlockEntity neighbour = serverLevel.getBlockEntity(neighbourPos);
            if (neighbour instanceof RackHost host && host.storage() != null) {
                found = new RackInventoryHandle(host.storage());
                foundPos = neighbourPos;
                break;
            }
            var multiblockRack = io.github.muxue1230.mi.storage.port.MultiblockRackLookup.rackLogicAt(
                    serverLevel, neighbourPos);
            if (multiblockRack != null && multiblockRack.storage() != null) {
                found = new RackInventoryHandle(multiblockRack.storage());
                BlockPos controllerPos = io.github.muxue1230.mi.storage.port.MultiblockRackLookup.controllerPosAt(
                        serverLevel, neighbourPos);
                foundPos = controllerPos != null ? controllerPos : neighbourPos;
                break;
            }
        }
        // 其次任意统一整库宿主（Asrs / MiniLoad / LaneRack / BulkSilo / Silo / YardStake）
        if (found == null) {
            for (Direction side : Direction.values()) {
                BlockPos neighbourPos = worldPosition.relative(side);
                if (!serverLevel.isLoaded(neighbourPos)) {
                    sawUnloaded = true;
                    continue;
                }
                if (serverLevel.getBlockEntity(neighbourPos) instanceof StorageHost) {
                    InventoryHandle generic = StorageInventoryProvider.INSTANCE.handle(
                            serverLevel, neighbourPos, side.getOpposite());
                    if (generic != null) {
                        found = generic;
                        foundPos = neighbourPos;
                        break;
                    }
                }
            }
        }
        awaitingChunks = found == null && sawUnloaded;
        if (awaitingChunks) {
            retryDelay = Math.min(400, retryDelay * 2);
            nextRetryTick = serverLevel.getGameTime() + retryDelay;
        } else {
            retryDelay = 10;
        }
        if (found != handle || !java.util.Objects.equals(foundPos, boundPos)) {
            this.handle = found;
            this.boundPos = foundPos;
            setChanged();
        }
    }

    /** 货架快路径直接改 RackStorage 时，置脏邻接宿主控制器。 */
    private void markBoundChanged() {
        if (boundPos != null && getLevel() instanceof ServerLevel serverLevel
                && serverLevel.isLoaded(boundPos)
                && serverLevel.getBlockEntity(boundPos) instanceof BlockEntity be) {
            be.setChanged();
        }
    }

    /** 推存储事件：仓库坐标取邻接宿主坐标（注入句柄无坐标时退回端口自身）。 */
    private void fireEvent(StorageEvent.Kind kind, ItemStack itemStack) {
        if (!(getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        BlockPos warehouse = boundPos != null ? boundPos : worldPosition;
        StorageEvents.fire(serverLevel, warehouse, kind, itemStack);
    }

    /**
     * 速率可注入：测试要确定性、接线也可能想覆盖配置值。
     *
     * @param items   散件吞吐
     * @param pallets 整托吞吐
     */
    public void setRateLimit(PortRateLimit items, PortRateLimit pallets) {
        this.limit = items;
        this.bucket = new TokenBucket(items);
        this.palletLimit = pallets;
        this.palletBucket = new TokenBucket(pallets);
    }

    public PortRateLimit itemsRateLimit() {
        return limit;
    }

    public PortRateLimit palletsRateLimit() {
        return palletLimit;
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

    // ---------------- ItemEndpoint ----------------

    /**
     * 整托 / 散件分流。
     *
     * <ul>
     *   <li>带 {@code pallet_id} → {@code insertPallet}（占库位 + 关联登记簿 + summary 记内容），
     *       受 {@code palletLimit}（每 tick 1 托）节流；</li>
     *   <li>散件 → {@code topUp} 只填**已有同种托盘**的空位（受 {@code bucket} 节流，
     *       可部分接受）；没有可填的托就整份拒绝 —— 散件不得凭空造出新的一托。</li>
     * </ul>
     */
    @Override
    public ItemStack insert(ItemStack stack, boolean simulate) {
        if (handle == null || stack.isEmpty()) {
            // 未绑定：整份拒绝（原样返回）
            return stack;
        }
        java.util.UUID palletId = io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem.palletId(stack);
        if (palletId != null) {
            if (handle instanceof io.github.muxue1230.mi.storage.port.RackInventoryHandle) {
                return insertPalletUnit(palletId, stack, simulate);
            }
            return insertPalletGeneric(stack, simulate);
        }
        if (handle instanceof io.github.muxue1230.mi.storage.port.RackInventoryHandle) {
            return insertLoose(stack, simulate);
        }
        return insertLooseGeneric(stack, simulate);
    }

    /** 非货架整库宿主的整托入库：按「托」逐次受整托节流（每 token 1 托），直接走宿主 ItemEndpoint。 */
    private ItemStack insertPalletGeneric(ItemStack stack, boolean simulate) {
        if (!(getLevel() instanceof ServerLevel serverLevel) || handle == null) {
            return stack;
        }
        ItemStack one = stack.copyWithCount(1);
        ItemStack dry = handle.insert(one, true);
        if (simulate) {
            if (dry == null || dry.isEmpty()) {
                ItemStack simulatedLeftover = stack.copy();
                simulatedLeftover.shrink(1);
                return simulatedLeftover;
            }
            return stack;
        }
        if (dry != null && !dry.isEmpty()) {
            return stack; // 宿主放不下：不耗整托令牌
        }
        if (palletBucket.take(1, serverLevel.getGameTime()) <= 0) {
            return stack;
        }
        ItemStack leftover = handle.insert(one, false);
        if (leftover != null && !leftover.isEmpty()) {
            return stack; // 宿主最终拒收：整份退回，不谎报已收
        }
        ItemStack rest = stack.copy();
        rest.shrink(1);
        return rest;
    }

    /** 非货架整库宿主的散件入库：受散件令牌桶节流，可部分接受，余量原样返回。 */
    private ItemStack insertLooseGeneric(ItemStack stack, boolean simulate) {
        if (handle == null) {
            return stack;
        }
        ItemStack dry = handle.insert(stack, true);
        int capacity = stack.getCount() - (dry == null ? 0 : dry.getCount());
        if (capacity <= 0) {
            return stack; // 宿主收不下：不耗令牌
        }
        if (simulate) {
            return dry == null ? ItemStack.EMPTY : dry;
        }
        long now = getLevel() == null ? 0L : getLevel().getGameTime();
        long allowed = bucket.take(capacity, now);
        if (allowed <= 0) {
            return stack;
        }
        int want = (int) Math.min(allowed, capacity);
        ItemStack leftoverFromHost = handle.insert(stack.copyWithCount(want), false);
        int left = leftoverFromHost == null ? 0 : leftoverFromHost.getCount();
        int accepted = want - left;
        if (accepted <= 0) {
            return stack;
        }
        ItemStack leftover = stack.copy();
        leftover.shrink(accepted);
        return leftover;
    }

    private ItemStack insertPalletUnit(java.util.UUID palletId, ItemStack stack, boolean simulate) {
        if (!(getLevel() instanceof ServerLevel serverLevel)) {
            return stack;
        }
        if (!(handle instanceof io.github.muxue1230.mi.storage.port.RackInventoryHandle rackHandle)) {
            return stack;
        }
        io.github.muxue1230.mi.storage.data.RackStorage storage = rackHandle.storage();
        io.github.muxue1230.mi.storage.data.PalletRecord record =
                io.github.muxue1230.mi.storage.data.PalletRegistry.get(serverLevel).get(palletId);
        if (record == null) {
            return stack; // 登记簿里没有这一托（不耗令牌）
        }
        if (storage.hasPallet(palletId)) {
            return stack; // 同一 UUID 已在架上：不得重复入库（模拟同口径，不耗令牌）
        }
        boolean enrichContainer = record.container() == null
                && stack.getItem() instanceof io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
        if (enrichContainer) {
            io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem palletItem =
                    (io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem) stack.getItem();
            record = new io.github.muxue1230.mi.storage.data.PalletRecord(record.id(), record.item(), record.count(),
                    record.label(), record.batch(), palletItem, palletItem.capacityStacks());
        }
        if (storage.index().free() <= 0) {
            return stack; // 架满：整份退回（模拟同口径，不耗令牌）
        }
        if (!simulate && palletBucket.take(1, serverLevel.getGameTime()) <= 0) {
            return stack; // 整托节流：palletsPerTick = 1
        }
        if (!simulate) {
            if (storage.insertPallet(record) < 0) {
                return stack; // 架满/重复：整份退回
            }
            if (enrichContainer) {
                io.github.muxue1230.mi.storage.data.PalletRegistry.get(serverLevel).update(palletId, record);
            }
            markBoundChanged();
            fireEvent(StorageEvent.Kind.STORE, stack.copyWithCount(1));
        }
        ItemStack leftover = stack.copy();
        leftover.shrink(1);
        return leftover;
    }

    private ItemStack insertLoose(ItemStack stack, boolean simulate) {
        if (!(handle instanceof io.github.muxue1230.mi.storage.port.RackInventoryHandle rackHandle)) {
            return stack;
        }
        io.github.muxue1230.mi.storage.data.RackStorage storage = rackHandle.storage();
        ItemStack dry = storage.topUp(stack, true);
        int capacity = stack.getCount() - dry.getCount();
        if (capacity <= 0) {
            return stack; // 没有可填的同种托盘（不耗令牌）
        }
        if (simulate) {
            return dry;
        }
        long now = getLevel() == null ? 0L : getLevel().getGameTime();
        long allowed = bucket.take(capacity, now);
        if (allowed <= 0) {
            return stack;
        }
        int want = (int) Math.min(allowed, capacity);
        ItemStack leftoverFromRack = storage.topUp(stack.copyWithCount(want), false);
        int accepted = want - leftoverFromRack.getCount();
        if (accepted <= 0) {
            return stack;
        }
        markBoundChanged();
        fireEvent(StorageEvent.Kind.STORE, stack.copyWithCount(accepted));
        ItemStack leftover = stack.copy();
        leftover.shrink(accepted);
        return leftover;
    }

    @Override
    public ItemStack extract(Predicate<ItemStack> filter, int maxCount, boolean simulate) {
        if (handle == null || maxCount <= 0) {
            return ItemStack.EMPTY;
        }
        boolean rack = handle instanceof io.github.muxue1230.mi.storage.port.RackInventoryHandle;
        // 先模拟探明将取出的物品：货架跨托盘 / 料箱穿梭库跨料箱会按请求量拼堆，
        // 非 64 堆叠物品（如末影珍珠单堆 16）可能拼出超堆 ItemStack，这里按物品单堆上限截断
        ItemStack preview = handle.extract(filter, maxCount, true);
        if (preview == null || preview.isEmpty()) {
            return ItemStack.EMPTY;
        }
        int cap = Math.max(1, preview.getMaxStackSize());
        if (preview.getCount() > cap) {
            if (simulate) {
                return preview.copyWithCount(cap);
            }
            preview = handle.extract(filter, cap, false);
        } else if (!simulate) {
            preview = handle.extract(filter, maxCount, false);
        }
        ItemStack out = preview == null ? ItemStack.EMPTY : preview;
        if (!simulate && rack && !out.isEmpty()) {
            // 通用整库句柄的 extract 由宿主自己推事件；货架快路径直接读 RackStorage，这里补推
            markBoundChanged();
            fireEvent(StorageEvent.Kind.RETRIEVE, out.copy());
        }
        return out;
    }

    @Override
    public int count(Predicate<ItemStack> filter) {
        if (handle == null) {
            return 0;
        }
        // 邻接整库宿主走宿主自己的 count：Asrs / 驶入式货架的单次 extract 只覆盖一个库位/巷道，
        // 用模拟取凑总量会漏计跨库位的库存
        if (boundPos != null && getLevel() instanceof ServerLevel serverLevel
                && serverLevel.isLoaded(boundPos)
                && serverLevel.getBlockEntity(boundPos) instanceof StorageHost host) {
            return host.count(filter);
        }
        // 注入句柄 / 非 StorageHost 宿主：句柄只暴露取放，没有只读计数 —— 用模拟取回凑总量
        return handle.extract(filter, Integer.MAX_VALUE, true).getCount();
    }

    // ---------------- DataLabeled / DataPointProvider ----------------

    @Override
    public String label() {
        return label;
    }

    @Override
    public void setLabel(String value) {
        this.label = value == null ? "" : value;
        setChanged();
    }

    /** 数据网络读数：是否已绑定宿主。 */
    /** PLC/基础控制器读键：BOUND（0/1）、ITEMS_RATE / PALLETS_RATE（每 tick 上限）。 */
    @Override
    public double readControl(String key) {
        String name = key == null ? "" : key.toUpperCase(java.util.Locale.ROOT);
        return switch (name) {
            case "BOUND" -> bound() ? 1.0 : 0.0;
            case "ITEMS_RATE" -> limit.perTick();
            case "PALLETS_RATE" -> palletLimit.perTick();
            default -> 0.0;
        };
    }

    @Override
    public void writeDataPoints(DataPointSink sink) {
        sink.put("bound", bound());
        sink.put("items_rate", limit.perTick());
        sink.put("pallets_rate", palletLimit.perTick());
    }

    // ---------------- 存读档 ----------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        // 接线是运行期状态，不存档；读档后重新扫邻接
        tag.putString(TAG_LABEL, label);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        bindingDirty = true;
        label = tag.getString(TAG_LABEL);
    }
}
