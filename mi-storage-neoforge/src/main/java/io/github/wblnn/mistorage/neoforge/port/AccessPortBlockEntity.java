package io.github.wblnn.mistorage.neoforge.port;

import io.github.muxue1230.mi.api.port.ItemEndpoint;
import io.github.muxue1230.mi.api.port.PortRateLimit;
import io.github.muxue1230.mi.api.port.TokenBucket;
import io.github.wblnn.mistorage.neoforge.MiStorageBlockEntities;
import io.github.wblnn.mistorage.port.RackHost;
import io.github.wblnn.mistorage.port.RackInventoryHandle;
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
 * 第一个 tick 扫六个邻接方块找实现 {@link RackHost} 的方块实体，取它的
 * {@link RackInventoryHandle}；宿主消失则解绑。</p>
 *
 * <p>{@link #setHandle} / {@link #clearHandle} 是留给 C1「推送接线」的注入口：
 * 等 Core 补了「端口 → 控制器」查询 API，由结构逻辑主动把 handle 推过来，
 * 那时邻接拉取退化成兜底。</p>
 *
 * <p><b>未绑定 = 关闭</b>：{@code insert} 整份拒绝、{@code extract} 返回空。</p>
 */
public class AccessPortBlockEntity extends BlockEntity implements ItemEndpoint, PortRateLimit.Limited {

    /**
     * 每 tick 吞吐上限。
     *
     * <p>Core 的服务端配置键是 {@code ports.itemsPerTick}（默认 64），但 mi-api 0.5.0
     * 没有公开读取该配置的入口 —— 所以这里锁默认值，等 API 补配置访问器再接。</p>
     */
    public static final int ITEMS_PER_TICK = 64;

    private final PortRateLimit limit = PortRateLimit.perTick(ITEMS_PER_TICK);
    private final TokenBucket bucket = new TokenBucket(limit);

    @Nullable
    private InventoryHandle handle;
    /** 需要重新扫邻接。放置/邻接变化/读档都会打这个标记。 */
    private boolean bindingDirty = true;

    public AccessPortBlockEntity(BlockPos pos, BlockState state) {
        super(MiStorageBlockEntities.ACCESS_PORT.get(), pos, state);
    }

    // ---------------- 接线 ----------------

    /** C1 推送接线的注入口。 */
    public void setHandle(@Nullable InventoryHandle handle) {
        this.handle = handle;
        this.bindingDirty = false;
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

    /** 服务端每 tick：脏了就重扫邻接。 */
    public void serverTick() {
        if (!bindingDirty) {
            return;
        }
        bindingDirty = false;
        refreshBinding();
    }

    private void refreshBinding() {
        if (!(getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        InventoryHandle found = null;
        for (Direction side : Direction.values()) {
            BlockEntity neighbour = serverLevel.getBlockEntity(worldPosition.relative(side));
            if (neighbour instanceof RackHost host && host.storage() != null) {
                found = new RackInventoryHandle(host.storage());
                break;
            }
        }
        if (found != handle) {
            this.handle = found;
            setChanged();
        }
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

    @Override
    public ItemStack insert(ItemStack stack, boolean simulate) {
        if (handle == null || stack.isEmpty()) {
            // 未绑定：整份拒绝（原样返回）
            return stack;
        }
        long now = getLevel() == null ? 0L : getLevel().getGameTime();
        long allowed = bucket.take(stack.getCount(), now);
        if (allowed <= 0) {
            return stack;
        }
        int moved = (int) Math.min(allowed, stack.getCount());
        ItemStack attempt = stack.copyWithCount(moved);
        ItemStack leftoverFromRack = handle.insert(attempt, simulate);
        int accepted = moved - leftoverFromRack.getCount();
        ItemStack leftover = stack.copy();
        leftover.shrink(accepted);
        return leftover;
    }

    @Override
    public ItemStack extract(Predicate<ItemStack> filter, int maxCount, boolean simulate) {
        if (handle == null || maxCount <= 0) {
            return ItemStack.EMPTY;
        }
        return handle.extract(filter, maxCount, simulate);
    }

    @Override
    public int count(Predicate<ItemStack> filter) {
        if (handle == null) {
            return 0;
        }
        // 句柄只暴露取放，没有只读计数 —— 用模拟取回凑总量
        return handle.extract(filter, Integer.MAX_VALUE, true).getCount();
    }

    // ---------------- 存读档 ----------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        // 接线是运行期状态，不存档；读档后重新扫邻接
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        bindingDirty = true;
    }
}
