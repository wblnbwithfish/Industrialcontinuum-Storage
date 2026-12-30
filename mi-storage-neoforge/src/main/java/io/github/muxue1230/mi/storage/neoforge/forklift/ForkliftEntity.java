package io.github.muxue1230.mi.storage.neoforge.forklift;

import io.github.muxue1230.mi.api.port.ItemEndpoint;
import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.port.MultiblockRackLookup;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Predicate;

/**
 * 托盘叉车（S1 收尾）：可骑乘的实体，持 1 个整托单元槽。
 *
 * <p>人工上下架：潜行 + 右键时 {@link #pickFrom} 从货架/辊筒/存取口/分拣器/称重台/托盘机/地面托盘取一托进槽；
 * {@link #placeInto} 把槽内那一托放进去。无空位/满则拒绝，拾放不复制不丢失。</p>
 *
 * <p>驾驶：普通右键叉车骑乘（{@code startRiding}）后，实体每 tick 沿**乘客的朝向**前进一点 ——
 * 服务端可算，所以 gametest 能验「骑上去会动」，不需要客户端输入。</p>
 *
 * <p><b>渲染</b>：{@code ForkliftRenderer} 用占位贴图贴一个长方体（世界里看得见），
 * 真模型留到美术 pass。</p>
 */
public class ForkliftEntity extends Entity implements ItemEndpoint {
    /** 被驾驶时每 tick 前进的距离（格）。 */
    public static final double RIDE_SPEED = 0.1D;

    private static final String TAG_UNIT = "unit";

    private static final EntityDataAccessor<ItemStack> DATA_CARGO =
            SynchedEntityData.defineId(ForkliftEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<ItemStack> DATA_CARGO_ITEM =
            SynchedEntityData.defineId(ForkliftEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Float> DATA_CARGO_FILL =
            SynchedEntityData.defineId(ForkliftEntity.class, EntityDataSerializers.FLOAT);

    @Nullable
    private ItemStack unit;

    public ForkliftEntity(EntityType<?> type, Level level) {
        super(type, level);
        // 保持无碰撞：骑乘时可穿过方块/设施自由移动（打开碰撞在 GameTest 下会让世界 tick 暴涨，实测卡死）
        this.noPhysics = true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_CARGO, ItemStack.EMPTY);
        builder.define(DATA_CARGO_ITEM, ItemStack.EMPTY);
        builder.define(DATA_CARGO_FILL, 0.0F);
    }

    // ---------------- 载货 ----------------

    @Nullable
    public ItemStack unit() {
        return unit == null ? null : unit.copy();
    }

    public boolean isEmpty() {
        return unit == null;
    }

    public ItemStack clientCargo() {
        ItemStack cargo = entityData.get(DATA_CARGO);
        return cargo == null ? ItemStack.EMPTY : cargo;
    }

    public ItemStack clientCargoItem() {
        ItemStack item = entityData.get(DATA_CARGO_ITEM);
        return item == null ? ItemStack.EMPTY : item;
    }

    public float clientCargoFill() {
        Float fill = entityData.get(DATA_CARGO_FILL);
        return fill == null ? 0.0F : Math.min(1.0F, Math.max(0.0F, fill));
    }

    private void syncCargo() {
        ItemStack cargo = unit == null || unit.isEmpty() ? ItemStack.EMPTY : unit.copy();
        entityData.set(DATA_CARGO, cargo);
        ItemStack itemIcon = ItemStack.EMPTY;
        float fill = 0.0F;
        if (!cargo.isEmpty() && level() instanceof ServerLevel sl) {
            UUID palletId = PalletItem.palletId(cargo);
            PalletRecord record = palletId == null ? null : PalletRegistry.get(sl).get(palletId);
            if (record != null && record.count() > 0 && record.item() != null && record.item() != Items.AIR) {
                itemIcon = new ItemStack(record.item(), 1);
                int cap = Math.max(1, record.effectiveCapacityStacks()
                        * Math.max(1, new ItemStack(record.item()).getMaxStackSize()));
                fill = Math.min(1.0F, Math.max(0.0F, record.count() / (float) cap));
            }
        }
        entityData.set(DATA_CARGO_ITEM, itemIcon);
        entityData.set(DATA_CARGO_FILL, fill);
    }

    // ---------------- ItemEndpoint ----------------

    @Override
    public ItemStack insert(ItemStack stack, boolean simulate) {
        if (stack.isEmpty() || PalletItem.palletId(stack) == null || unit != null) {
            return stack;
        }
        if (!simulate) {
            unit = stack.copyWithCount(1);
            syncCargo();
        }
        ItemStack leftover = stack.copy();
        leftover.shrink(1);
        return leftover;
    }

    @Override
    public ItemStack extract(Predicate<ItemStack> filter, int maxCount, boolean simulate) {
        if (unit == null || maxCount <= 0 || !filter.test(unit)) {
            return ItemStack.EMPTY;
        }
        ItemStack out = unit.copy();
        if (!simulate) {
            unit = null;
            syncCargo();
        }
        return out;
    }

    @Override
    public int count(Predicate<ItemStack> filter) {
        return unit != null && filter.test(unit) ? 1 : 0;
    }

    // ---------------- 人工上下架 ----------------

    /**
     * 从目标方块取一个整托进叉车槽。
     *
     * @return true 表示取到了
     */
    public boolean pickFrom(ServerLevel level, BlockPos pos) {
        if (unit != null) {
            return false; // 叉车槽已占
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof io.github.muxue1230.mi.storage.neoforge.rack.RackControllerBlockEntity host) {
            // 货架：取第一个占用库位的整托
            var rack = host.storage();
            for (int loc = 0; rack != null && loc < rack.slots(); loc++) {
                UUID id = rack.index().get(loc);
                if (id == null) {
                    continue;
                }
                PalletRecord taken = host.extractPallet(loc);
                if (taken != null) {
                    unit = PalletItem.withPallet(taken);
                    syncCargo();
                    return true;
                }
            }
            return false;
        }
        var mbHost = MultiblockRackLookup.hostAt(level, pos);
        if (mbHost != null && mbHost.storage() != null) {
            var rack = mbHost.storage();
            for (int loc = 0; loc < rack.slots(); loc++) {
                UUID id = rack.index().get(loc);
                if (id == null) {
                    continue;
                }
                PalletRecord taken = MultiblockRackLookup.extractPallet(level, pos, loc);
                if (taken != null) {
                    unit = PalletItem.withPallet(taken);
                    syncCargo();
                    return true;
                }
            }
            return false;
        }
        if (be instanceof io.github.muxue1230.mi.storage.neoforge.pallet.PalletBlockEntity pallet) {
            // 地面上摆着的托盘 / 物料笼方块：连方块带记录一起提走（抑制 onRemove 的兜底掉落）
            PalletItem container = pallet.getBlockState().getBlock()
                    instanceof io.github.muxue1230.mi.storage.neoforge.pallet.PalletBlock block
                    ? block.palletItem() : null;
            if (container == null) {
                return false;
            }
            UUID id = pallet.palletId();
            pallet.markDropped();
            level.removeBlock(pos, false);
            unit = id == null ? new ItemStack(container) : PalletItem.withPallet(container, id);
            syncCargo();
            return true;
        }
        if (be instanceof io.github.muxue1230.mi.storage.neoforge.palletmachine.PalletMachineBlockEntity machine) {
            // 码垛机 / 拆垛机的托盘槽：取走槽内整托或回收的空托
            ItemStack pallet = machine.palletSlot();
            if (pallet.isEmpty() || !(pallet.getItem() instanceof PalletItem)) {
                return false;
            }
            machine.setItem(io.github.muxue1230.mi.storage.neoforge.palletmachine.PalletMachineBlockEntity.PALLET_SLOT,
                    ItemStack.EMPTY);
            unit = pallet.copyWithCount(1);
            syncCargo();
            return true;
        }
        if (be instanceof ItemEndpoint endpoint) {
            ItemStack got = endpoint.extract(stack -> PalletItem.palletId(stack) != null, 1, false);
            if (got.isEmpty()) {
                return false;
            }
            unit = got.copyWithCount(1);
            syncCargo();
            return true;
        }
        return false;
    }

    /**
     * 把槽内整托放进目标方块。
     *
     * @return true 表示放进去了
     */
    public boolean placeInto(ServerLevel level, BlockPos pos) {
        if (unit == null) {
            return false;
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) {
            // 空位：把整托/空托放成地面上的托盘 / 物料笼方块（保留 pallet_id）
            if (!level.getBlockState(pos).canBeReplaced()
                    || !(unit.getItem() instanceof PalletItem palletItem)
                    || !(palletItem.getBlock()
                    instanceof io.github.muxue1230.mi.storage.neoforge.pallet.PalletBlock)) {
                return false;
            }
            level.setBlockAndUpdate(pos, palletItem.getBlock().defaultBlockState());
            if (level.getBlockEntity(pos)
                    instanceof io.github.muxue1230.mi.storage.neoforge.pallet.PalletBlockEntity placed) {
                UUID id = PalletItem.palletId(unit);
                if (id != null) {
                    placed.setPalletId(id);
                }
            }
            unit = null;
            syncCargo();
            return true;
        }
        if (be instanceof io.github.muxue1230.mi.storage.neoforge.rack.RackControllerBlockEntity host) {
            UUID id = PalletItem.palletId(unit);
            if (id == null) {
                return false;
            }
            PalletRecord record = PalletRegistry.get(level).get(id);
            if (record == null) {
                return false;
            }
            if (record.container() == null && unit.getItem() instanceof PalletItem palletItem) {
                record = new PalletRecord(record.id(), record.item(), record.count(), record.label(), record.batch(),
                        palletItem, palletItem.capacityStacks());
                PalletRegistry.get(level).update(id, record);
            }
            if (host.insertPallet(record) < 0) {
                return false; // 架满：拒绝，单元留在叉车上
            }
            unit = null;
            syncCargo();
            return true;
        }
        var mbHost = MultiblockRackLookup.hostAt(level, pos);
        if (mbHost != null) {
            UUID id = PalletItem.palletId(unit);
            if (id == null) {
                return false;
            }
            PalletRecord record = PalletRegistry.get(level).get(id);
            if (record == null) {
                return false;
            }
            if (record.container() == null && unit.getItem() instanceof PalletItem palletItem) {
                record = new PalletRecord(record.id(), record.item(), record.count(), record.label(), record.batch(),
                        palletItem, palletItem.capacityStacks());
                PalletRegistry.get(level).update(id, record);
            }
            if (MultiblockRackLookup.insertPallet(level, pos, record) < 0) {
                return false;
            }
            unit = null;
            syncCargo();
            return true;
        }
        if (be instanceof io.github.muxue1230.mi.storage.neoforge.palletmachine.PalletMachineBlockEntity machine) {
            // 拆垛机托盘槽收带记录的整托（canPlaceItem 校验）；码垛机托盘槽只出不进
            int slot = io.github.muxue1230.mi.storage.neoforge.palletmachine.PalletMachineBlockEntity.PALLET_SLOT;
            if (!machine.getItem(slot).isEmpty() || !machine.canPlaceItem(slot, unit)) {
                return false;
            }
            machine.setItem(slot, unit.copyWithCount(1));
            unit = null;
            syncCargo();
            return true;
        }
        if (be instanceof ItemEndpoint endpoint) {
            if (!endpoint.insert(unit.copy(), false).isEmpty()) {
                return false; // 对方满了
            }
            unit = null;
            syncCargo();
            return true;
        }
        return false;
    }

    /** 叉车被移除时把所载整托掉出来（守恒）。 */
    public void dropUnit() {
        if (unit == null || !(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        var stack = unit.copy();
        unit = null;
        syncCargo();
        var item = new net.minecraft.world.entity.item.ItemEntity(
                serverLevel, getX(), getY() + 0.5D, getZ(), stack);
        serverLevel.addFreshEntity(item);
    }

    /** 可被客户端射线选中（原版 {@code Entity} 默认 false，否则右键点不到、无法骑乘/上下架）。 */
    @Override
    public boolean isPickable() {
        return true;
    }

    /**
     * 玩家右键叉车：
     * <ul>
     *   <li>普通右键：骑乘驾驶（沿乘客朝向固定速度前进，无碰撞可穿行）；</li>
     *   <li>潜行 + 右键：空槽时从叉车紧邻的方块里找一托取走（优先玩家朝向侧，找不到再试其余相邻面）；
     *       槽里有货时放到紧邻的可放位置（跳过被玩家/生物占着的格子，优先玩家朝向侧）。</li>
     * </ul>
     */
    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return InteractionResult.SUCCESS;
        }
        if (!player.isSecondaryUseActive()) {
            if (player.getVehicle() != null) {
                return InteractionResult.PASS;
            }
            return player.startRiding(this, true) ? InteractionResult.CONSUME : InteractionResult.PASS;
        }
        BlockPos base = blockPosition();
        Direction[] order = searchOrder(player);
        if (unit == null) {
            for (Direction dir : order) {
                if (pickFrom(serverLevel, base.relative(dir))) {
                    return InteractionResult.CONSUME;
                }
            }
            return InteractionResult.PASS;
        }
        for (Direction dir : order) {
            BlockPos target = base.relative(dir);
            if (!canPlaceInto(serverLevel, target)) {
                continue;
            }
            if (placeInto(serverLevel, target)) {
                return InteractionResult.CONSUME;
            }
        }
        return InteractionResult.PASS;
    }

    /** 相邻面搜索顺序：先玩家朝向侧（保持与旧交互一致），再左右 / 背面 / 上下。 */
    private static Direction[] searchOrder(Player player) {
        Direction facing = Direction.fromYRot(player.getYRot());
        return new Direction[]{
                facing, facing.getClockWise(), facing.getCounterClockWise(),
                facing.getOpposite(), Direction.UP, Direction.DOWN
        };
    }

    /** 放置前检查：空位不能被玩家/生物占着（别把托盘塞到脚底下），机器/货架等方块位不受此限。 */
    private boolean canPlaceInto(ServerLevel level, BlockPos pos) {
        if (!level.getBlockState(pos).canBeReplaced()) {
            return true;
        }
        return level.getEntitiesOfClass(Entity.class, new AABB(pos),
                e -> e != this && !e.isSpectator() && !(e instanceof ItemEntity)).isEmpty();
    }

    // ---------------- 骑乘 ----------------

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return this.getPassengers().isEmpty();
    }

    @Override
    protected void positionRider(Entity passenger, MoveFunction moveFunction) {
        if (!this.hasPassenger(passenger)) {
            return;
        }
        moveFunction.accept(passenger, this.getX(), this.getY() + 0.6D, this.getZ());
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            return;
        }
        // 被驾驶时沿乘客朝向前进并同步车头朝向
        if (getFirstPassenger() instanceof LivingEntity rider) {
            this.setYRot(rider.getYRot());
            Vec3 forward = Vec3.directionFromRotation(0.0F, rider.getYRot()).scale(RIDE_SPEED);
            this.setDeltaMovement(forward);
            this.move(net.minecraft.world.entity.MoverType.SELF, this.getDeltaMovement());
        } else {
            this.setDeltaMovement(Vec3.ZERO);
        }
    }

    /**
     * 被移除时掉出所载整托（守恒）。
     *
     * <p>不能只在 {@code tick()} 里判 {@code isRemoved()} —— 被移除的实体不再 tick，
     * 那个分支是死代码。真正的收尾点是这里。</p>
     */
    @Override
    public void remove(net.minecraft.world.entity.Entity.RemovalReason reason) {
        // 只在「真被销毁」时掉托。UNLOADED_TO_CHUNK / 存盘路径不该掉 ——
        // 那里掉出来就是复制（实体还会被存回磁盘，物品又多一份）。
        if (reason.shouldDestroy()) {
            dropUnit();
        }
        super.remove(reason);
    }

    /** 诊断用：把 canAddPassenger 暴露给测试（原方法是 protected）。 */
    public boolean debugCanAddPassenger(net.minecraft.world.entity.Entity passenger) {
        return this.canAddPassenger(passenger);
    }
    // ---------------- 存读档 ----------------

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (unit != null) {
            tag.put(TAG_UNIT, unit.save(this.level().registryAccess()));
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        unit = tag.contains(TAG_UNIT) ? ItemStack.parseOptional(this.level().registryAccess(), tag.getCompound(TAG_UNIT)) : null;
        if (unit != null && unit.isEmpty()) {
            unit = null;
        }
        syncCargo();
    }
}
