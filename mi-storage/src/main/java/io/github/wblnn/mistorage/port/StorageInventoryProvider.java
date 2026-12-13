package io.github.wblnn.mistorage.port;

import io.github.muxue1230.mi.api.inventory.InventoryHandle;
import io.github.muxue1230.mi.api.inventory.InventoryProvider;
import io.github.muxue1230.mi.api.inventory.InventoryView;
import io.github.wblnn.mistorage.data.PalletRecord;
import io.github.wblnn.mistorage.data.RackStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 仓储整库视图提供者（priority 10，优先于 Core 的单方块能力）。
 *
 * <p>真实解析：{@code pos} 处的方块实体实现 {@link RackHost} 就交出它的整库状态，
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
        RackHost host = hostAt(level, pos);
        if (host == null) {
            return null;
        }
        return snapshot(host.storage());
    }

    @Override
    public InventoryHandle handle(ServerLevel level, BlockPos pos, Direction side) {
        RackHost host = hostAt(level, pos);
        return host == null ? null : new RackInventoryHandle(host.storage());
    }

    /** 取宿主；区块没加载、方块实体不存在、或没实现 {@link RackHost} 都算没有宿主。 */
    private static RackHost hostAt(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || !level.isLoaded(pos)) {
            return null;
        }
        BlockEntity be = level.getBlockEntity(pos);
        return be instanceof RackHost host ? host : null;
    }

    private static InventoryView snapshot(RackStorage storage) {
        List<ItemStack> stacks = new ArrayList<>();
        for (int loc = 0; loc < storage.slots(); loc++) {
            UUID id = storage.index().get(loc);
            if (id == null) {
                continue;
            }
            PalletRecord record = storage.store().get(id);
            if (record == null) {
                continue;
            }
            stacks.add(new ItemStack(record.item(), record.count()));
        }
        return new SnapshotView(stacks);
    }

    /** 当前 tick 的快照；{@code get} 一律返回副本。 */
    private static final class SnapshotView implements InventoryView {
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
