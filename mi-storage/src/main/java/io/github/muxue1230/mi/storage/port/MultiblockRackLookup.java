package io.github.muxue1230.mi.storage.port;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.api.multiblock.StructureApi;
import io.github.muxue1230.mi.api.multiblock.StructureLogic;
import io.github.muxue1230.mi.api.multiblock.StructureRef;
import io.github.muxue1230.mi.api.storage.StorageEvent;
import io.github.muxue1230.mi.storage.MiStorage;
import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.RackStorage;
import io.github.muxue1230.mi.storage.logic.PalletMaterializer;
import io.github.muxue1230.mi.storage.logic.RackLogic;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Core 多方块结构查询适配（mi-api 0.9.0）：经 {@link StructureApi#structureAt} /
 * {@link StructureApi#logicAt} 从控制器或任意已加载成员方块解析已成型的 {@link RackLogic}，
 * 不加载未加载区块，也不缓存逻辑实例。
 */
public final class MultiblockRackLookup {
    private MultiblockRackLookup() {}

    /** 查询指定坐标所属已成型且复验通过的 {@link RackLogic}（控制器或任意成员均可）。 */
    public static @Nullable RackLogic rackLogicAt(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || !level.isLoaded(pos)) {
            return null;
        }
        StructureApi structures = MiApi.structures();
        if (structures == null) {
            return null;
        }
        Optional<StructureLogic> logic = structures.logicAt(level, pos);
        if (logic.isPresent() && logic.get() instanceof RackLogic rackLogic && rackLogic.storage() != null) {
            return rackLogic;
        }
        return null;
    }

    /** 查询指定坐标所属结构的控制器坐标（成员或控制器均可）；未成型/未加载返回 null。 */
    public static @Nullable BlockPos controllerPosAt(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || !level.isLoaded(pos)) {
            return null;
        }
        StructureApi structures = MiApi.structures();
        if (structures == null) {
            return null;
        }
        return structures.structureAt(level, pos).map(StructureRef::controllerPos).orElse(null);
    }

    /**
     * 若指定坐标属于已成型且复验通过的多方块货架（控制器或成员），返回当次调用有效的
     * {@link RackHost} 视图/读写适配；否则返回 null。
     */
    public static @Nullable RackHost hostAt(ServerLevel level, BlockPos pos) {
        RackLogic rackLogic = rackLogicAt(level, pos);
        if (rackLogic == null) {
            return null;
        }
        BlockPos controllerPos = controllerPosAt(level, pos);
        return new MultiblockRackHost(level, controllerPos != null ? controllerPos : pos.immutable(),
                rackLogic.storage());
    }

    /**
     * 整托从多方块货架取出（匹配 {@code RackControllerBlockEntity#extractPallet} 语义）：
     * 变更后标记控制器脏并触发 {@link StorageEvent.Kind#RETRIEVE}。
     */
    public static @Nullable PalletRecord extractPallet(ServerLevel level, BlockPos pos, int loc) {
        RackHost host = hostAt(level, pos);
        if (host == null || host.storage() == null) {
            return null;
        }
        if (loc < 0 || loc >= host.storage().slots()) {
            return null;
        }
        BlockPos ctrlPos = controllerPosAt(level, pos);
        BlockPos eventPos = ctrlPos != null ? ctrlPos : pos.immutable();
        PalletRecord taken = host.storage().extractPallet(loc);
        if (taken != null) {
            markControllerChanged(level, eventPos);
            StorageEvents.fire(level, eventPos, StorageEvent.Kind.RETRIEVE, materialize(taken));
        }
        return taken;
    }

    /**
     * 整托上架到多方块货架（匹配 {@code RackControllerBlockEntity#insertPallet} 语义）：
     * 变更后标记控制器脏并触发 {@link StorageEvent.Kind#STORE}；失败返回 -1。
     */
    public static int insertPallet(ServerLevel level, BlockPos pos, PalletRecord record) {
        if (record == null || record.id() == null) {
            return -1;
        }
        RackHost host = hostAt(level, pos);
        if (host == null || host.storage() == null) {
            return -1;
        }
        BlockPos ctrlPos = controllerPosAt(level, pos);
        BlockPos eventPos = ctrlPos != null ? ctrlPos : pos.immutable();
        int loc = host.storage().insertPallet(record);
        if (loc >= 0) {
            markControllerChanged(level, eventPos);
            StorageEvents.fire(level, eventPos, StorageEvent.Kind.STORE, materialize(record));
        }
        return loc;
    }

    private static ItemStack materialize(PalletRecord record) {
        PalletMaterializer materializer = MiStorage.palletMaterializer();
        if (materializer != null) {
            ItemStack stack = materializer.filled(record);
            if (stack != null && !stack.isEmpty()) {
                return stack;
            }
        }
        if (record.item() == null || record.count() <= 0) {
            return ItemStack.EMPTY;
        }
        return new ItemStack(record.item(), record.count());
    }

    private static void markControllerChanged(ServerLevel level, BlockPos controllerPos) {
        if (level != null && controllerPos != null && level.isLoaded(controllerPos)) {
            var be = level.getBlockEntity(controllerPos);
            if (be != null) {
                be.setChanged();
            }
        }
    }

    private static final class MultiblockRackHost implements RackHost {
        private final ServerLevel level;
        private final BlockPos controllerPos;
        private final RackStorage storage;

        MultiblockRackHost(ServerLevel level, BlockPos controllerPos, RackStorage storage) {
            this.level = level;
            this.controllerPos = controllerPos;
            this.storage = storage;
        }

        @Override
        public RackStorage storage() {
            return storage;
        }

        @Override
        public ItemStack insert(ItemStack stack, boolean simulate) {
            if (stack == null || stack.isEmpty()) {
                return ItemStack.EMPTY;
            }
            int before = stack.getCount();
            ItemStack leftover = storage.insert(stack, simulate);
            int left = leftover == null ? 0 : leftover.getCount();
            int accepted = before - left;
            if (!simulate && accepted > 0) {
                markControllerChanged();
                StorageEvents.fire(level, controllerPos, StorageEvent.Kind.STORE, stack.copyWithCount(accepted));
            }
            return leftover == null ? ItemStack.EMPTY : leftover;
        }

        @Override
        public ItemStack extract(Predicate<ItemStack> filter, int maxCount, boolean simulate) {
            ItemStack out = storage.extract(filter, maxCount, simulate);
            if (!simulate && out != null && !out.isEmpty()) {
                markControllerChanged();
                StorageEvents.fire(level, controllerPos, StorageEvent.Kind.RETRIEVE, out.copy());
            }
            return out == null ? ItemStack.EMPTY : out;
        }

        @Override
        public int count(Predicate<ItemStack> filter) {
            long total = 0L;
            for (ItemStack stack : snapshot()) {
                if (!stack.isEmpty() && (filter == null || filter.test(stack))) {
                    total += stack.getCount();
                }
            }
            return (int) Math.min(Integer.MAX_VALUE, total);
        }

        @Override
        public int slots() {
            return storage.slots();
        }

        @Override
        public int occupied() {
            return storage.index().occupied();
        }

        @Override
        public long totalCount() {
            return storage.totalCount();
        }

        @Override
        public long countItem(Item item) {
            return item == null ? 0L : storage.summary().count(item);
        }

        @Override
        public int kinds() {
            return storage.summary().itemKinds();
        }

        @Override
        public List<ItemStack> snapshot() {
            List<ItemStack> stacks = new ArrayList<>(storage.slots());
            for (int loc = 0; loc < storage.slots(); loc++) {
                UUID id = storage.index().get(loc);
                PalletRecord record = id == null ? null : storage.store().get(id);
                stacks.add(record == null ? ItemStack.EMPTY : new ItemStack(record.item(), record.count()));
            }
            return stacks;
        }

        private void markControllerChanged() {
            if (level.isLoaded(controllerPos)) {
                var be = level.getBlockEntity(controllerPos);
                if (be != null) {
                    be.setChanged();
                }
            }
        }
    }
}
