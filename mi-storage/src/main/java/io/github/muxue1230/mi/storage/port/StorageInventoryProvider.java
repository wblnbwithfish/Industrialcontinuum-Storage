package io.github.muxue1230.mi.storage.port;

import io.github.muxue1230.mi.api.inventory.InventoryHandle;
import io.github.muxue1230.mi.api.inventory.InventoryProvider;
import io.github.muxue1230.mi.api.inventory.InventoryView;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.function.Predicate;

/**
 * 仓储整库视图提供者（priority 10，优先于 Core 的单方块能力）。
 *
 * <p>真实解析：{@code pos} 处的方块实体实现 {@link StorageHost}（含继承它的 {@link RackHost}
 * 货架控制器，以及立体仓库 / 料箱穿梭库 / 驶入式货架 / 料仓 / 堆场标桩等）就交出它的整库状态；
 * 否则返回 {@code null} 交给下一优先级的来源（Core 的单方块能力）。</p>
 *
 * <p>视图口径（计费按这个走）：{@code slots()} = **占用库位数**，
 * {@code get(i)} = 第 i 个占用库位的（物品, 数量）副本，按库位升序。
 * 空库位不进视图，所以「空闲库位」不等于「空槽」。</p>
 *
 * <p>没有宿主时不再返回 {@link InventoryView#EMPTY}：那会把整库来源钉死成空，
 * 让后面优先级更低的来源永远轮不到。</p>
 */
public final class StorageInventoryProvider implements InventoryProvider {
    public static final StorageInventoryProvider INSTANCE = new StorageInventoryProvider();

    private StorageInventoryProvider() {}

    @Override
    public InventoryView view(ServerLevel level, BlockPos pos, Direction side) {
        StorageHost host = storageHostAt(level, pos);
        return host == null ? null : host.view();
    }

    @Override
    public InventoryHandle handle(ServerLevel level, BlockPos pos, Direction side) {
        StorageHost host = storageHostAt(level, pos);
        return host == null ? null : new EndpointHandle(host);
    }

    /** 取整库宿主（{@link StorageHost} 或已成型的 Core 多方块货架成员/控制器）；未加载或未实现都返回 null。 */
    private static StorageHost storageHostAt(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || !level.isLoaded(pos)) {
            return null;
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof StorageHost host) {
            return host;
        }
        return MultiblockRackLookup.hostAt(level, pos);
    }

    /**
     * 整库宿主的写侧句柄：直接委托宿主自己的 {@code insert/extract}。
     * 宿主实现内部已负责 {@code setChanged} 与存储事件，这里不再包 {@link EventFiringHandle}
     * （否则会重复推两次事件）。
     */
    private static final class EndpointHandle implements InventoryHandle {
        private final StorageHost host;

        EndpointHandle(StorageHost host) {
            this.host = host;
        }

        @Override
        public ItemStack insert(ItemStack stack, boolean simulate) {
            if (stack == null || stack.isEmpty()) {
                return ItemStack.EMPTY;
            }
            return host.insert(stack, simulate);
        }

        @Override
        public ItemStack extract(Predicate<ItemStack> filter, int max, boolean simulate) {
            return host.extract(filter, max, simulate);
        }
    }
}
