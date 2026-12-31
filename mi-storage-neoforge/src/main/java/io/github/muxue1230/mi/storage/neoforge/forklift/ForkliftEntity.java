package io.github.muxue1230.mi.storage.neoforge.forklift;

import io.github.muxue1230.mi.api.port.ItemEndpoint;
import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.port.MultiblockRackLookup;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Predicate;

/**
 * 托盘叉车（工业驾驶版）：可骑乘、汽车式操控、真实重力/碰撞/爬半砖、左键回收与门架升降取放。
 *
 * <ul>
 *   <li><b>驾驶（汽车式）</b>：普通右键上车；W 加速前进、S 刹车并倒车、A/D 转向（不随鼠标视角乱转，倒车反向转向），
 *       松手自动滑行刹停；具备重力、墙体阻挡与 {@code 0.6} 格步高（可爬半砖/台阶）。</li>
 *   <li><b>骑乘货叉操作</b>：按 R 键取放车头前方 1–2 格托盘/货架（按当前门架层高优先搜索），
 *       按 V 键循环切换门架高度（0=底层、1=+1格、2=+2格）。</li>
 *   <li><b>下车人工上下架</b>：潜行 + 右键叉车沿相邻面搜索（优先玩家朝向侧）取放整托。</li>
 *   <li><b>左键回收</b>：非骑乘状态下玩家左键敲拆叉车，生存模式返还叉车生成物品；无论模式所载整托一律守恒掉落。</li>
 * </ul>
 */
public class ForkliftEntity extends Entity implements ItemEndpoint {
    /** 前进极速（格/tick）。 */
    public static final double MAX_FORWARD_SPEED = 0.22D;
    /** 倒车极速（格/tick）。 */
    public static final double MAX_REVERSE_SPEED = 0.12D;
    /** 前进加速度（格/tick²）。 */
    public static final double ACCEL_PER_TICK = 0.025D;
    /** 倒车加速度（格/tick²）。 */
    public static final double REVERSE_ACCEL_PER_TICK = 0.018D;
    /** 反向刹车减速度（格/tick²）。 */
    public static final double BRAKE_DECEL_PER_TICK = 0.045D;
    /** 松油门滑行减速度（格/tick²）。 */
    public static final double COAST_DECEL_PER_TICK = 0.025D;
    /** 转向角速度（度/tick）。 */
    public static final float TURN_SPEED_DEG = 4.5F;
    /** 重力加速度（格/tick²）。 */
    public static final double GRAVITY = 0.08D;
    /** 最大门架高度档位（0=地面、1=+1格、2=+2格）。 */
    public static final int MAX_MAST_LEVEL = 2;

    /** 兼容保留：等同前进极速。 */
    public static final double RIDE_SPEED = MAX_FORWARD_SPEED;

    private static final String TAG_UNIT = "unit";
    private static final String TAG_MAST_LEVEL = "mast_level";

    private static final EntityDataAccessor<ItemStack> DATA_CARGO =
            SynchedEntityData.defineId(ForkliftEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<ItemStack> DATA_CARGO_ITEM =
            SynchedEntityData.defineId(ForkliftEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Float> DATA_CARGO_FILL =
            SynchedEntityData.defineId(ForkliftEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_MAST_LEVEL =
            SynchedEntityData.defineId(ForkliftEntity.class, EntityDataSerializers.INT);

    @Nullable
    private ItemStack unit;
    private int mastLevel;

    // 驾驶输入与状态（由客户端输入或测试直接驱动）
    private float inputThrottle;
    private float inputSteer;
    private double forwardSpeed;

    // 客户端门架平滑插值
    private float prevRenderLiftHeight;
    private float renderLiftHeight;

    // 客户端远端实体插值
    private int lerpSteps;
    private double lerpX;
    private double lerpY;
    private double lerpZ;
    private double lerpYRot;
    private double lerpXRot;

    public ForkliftEntity(EntityType<?> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_CARGO, ItemStack.EMPTY);
        builder.define(DATA_CARGO_ITEM, ItemStack.EMPTY);
        builder.define(DATA_CARGO_FILL, 0.0F);
        builder.define(DATA_MAST_LEVEL, 0);
    }

    @Override
    public float maxUpStep() {
        return 0.6F;
    }

    @Override
    public ItemStack getPickResult() {
        return new ItemStack(MiStorageBlocks.FORKLIFT_SPAWN_ITEM.get());
    }

    // ---------------- 载货与门架高度 ----------------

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

    public int mastLevel() {
        return level().isClientSide ? entityData.get(DATA_MAST_LEVEL) : mastLevel;
    }

    private float targetLiftHeight() {
        int level = Mth.clamp(mastLevel(), 0, MAX_MAST_LEVEL);
        return level * 0.90F + (!clientCargo().isEmpty() && level == 0 ? 0.14F : 0.0F);
    }

    /** 客户端渲染用平滑货叉抬升高度。 */
    public float renderLiftHeight(float partialTick) {
        return Mth.lerp(partialTick, prevRenderLiftHeight, renderLiftHeight);
    }

    /** 循环切换门架高度档位（0 → 1 → 2 → 0）。 */
    public boolean cycleMastLevel(@Nullable Player player) {
        mastLevel = (mastLevel + 1) % (MAX_MAST_LEVEL + 1);
        entityData.set(DATA_MAST_LEVEL, mastLevel);
        if (player != null) {
            player.displayClientMessage(
                    Component.translatable("message.mi_storage.forklift.mast", String.valueOf(mastLevel)), true);
        }
        return true;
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

    // ---------------- 人工上下架与骑乘货叉动作 ----------------

    /**
     * 从目标方块取一个整托进叉车槽。
     *
     * @return true 表示取到了
     */
    public boolean pickFrom(ServerLevel level, BlockPos pos) {
        if (unit != null || !level.isInWorldBounds(pos) || !level.isLoaded(pos)) {
            return false; // 叉车槽已占或目标越界/未加载
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof io.github.muxue1230.mi.storage.neoforge.rack.RackControllerBlockEntity host) {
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
        if (unit == null || !level.isInWorldBounds(pos) || !level.isLoaded(pos)) {
            return false;
        }
        BlockEntity be = level.getBlockEntity(pos);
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
                return false;
            }
            unit = null;
            syncCargo();
            return true;
        }
        // 多方块货架成员（RackBayBlock）无 BlockEntity，必须在 be == null 地面放置分支之前检查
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
        if (be == null) {
            if (!level.getBlockState(pos).canBeReplaced()
                    || !(unit.getItem() instanceof PalletItem palletItem)
                    || !(palletItem.getBlock()
                    instanceof io.github.muxue1230.mi.storage.neoforge.pallet.PalletBlock)) {
                return false;
            }
            if (!level.setBlockAndUpdate(pos, palletItem.getBlock().defaultBlockState())) {
                return false;
            }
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
        if (be instanceof io.github.muxue1230.mi.storage.neoforge.palletmachine.PalletMachineBlockEntity machine) {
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
                return false;
            }
            unit = null;
            syncCargo();
            return true;
        }
        return false;
    }

    /**
     * 骑乘态货叉操作（按 R 触发）：
     * 按当前门架高度优先搜索车头前方 1–2 格进行取放；
     * 放货时优先放入货架/机器/端点，找不到才放回地面空位（避免空中悬放）。
     */
    public boolean performForkAction(ServerLevel level, @Nullable Player player) {
        Direction facing = Direction.fromYRot(this.getYRot());
        BlockPos base = this.blockPosition();
        int[] yOffsets = mastPriorityOffsets();

        if (unit == null) {
            for (int dy : yOffsets) {
                if (pickFrom(level, base.relative(facing, 1).above(dy))
                        || pickFrom(level, base.relative(facing, 2).above(dy))) {
                    notifyAction(player, "message.mi_storage.forklift.picked");
                    return true;
                }
            }
            for (int dy : yOffsets) {
                if (pickFrom(level, base.above(dy))) {
                    notifyAction(player, "message.mi_storage.forklift.picked");
                    return true;
                }
            }
            notifyAction(player, "message.mi_storage.forklift.no_target");
            return false;
        }

        // Pass 1：优先放进货架、机器或端点方块
        for (int dy : yOffsets) {
            for (int dist = 1; dist <= 2; dist++) {
                BlockPos target = base.relative(facing, dist).above(dy);
                if (!level.isInWorldBounds(target) || !level.isLoaded(target)) {
                    continue;
                }
                if (level.getBlockEntity(target) != null || MultiblockRackLookup.hostAt(level, target) != null) {
                    if (placeInto(level, target)) {
                        notifyAction(player, "message.mi_storage.forklift.placed");
                        return true;
                    }
                }
            }
        }
        // Pass 2：无合适货架/机器时放回地面空位（不悬空放置）
        for (int dist = 1; dist <= 2; dist++) {
            BlockPos target = base.relative(facing, dist);
            if (!level.isInWorldBounds(target) || !level.isLoaded(target)) {
                continue;
            }
            if (level.getBlockEntity(target) == null && canPlaceInto(level, target) && placeInto(level, target)) {
                notifyAction(player, "message.mi_storage.forklift.placed");
                return true;
            }
        }
        notifyAction(player, "message.mi_storage.forklift.cannot_place");
        return false;
    }

    private int[] mastPriorityOffsets() {
        int[] offsets = new int[MAX_MAST_LEVEL + 1];
        int current = Mth.clamp(mastLevel, 0, MAX_MAST_LEVEL);
        offsets[0] = current;
        int idx = 1;
        for (int dy = 0; dy <= MAX_MAST_LEVEL; dy++) {
            if (dy != current) {
                offsets[idx++] = dy;
            }
        }
        return offsets;
    }

    private static void notifyAction(@Nullable Player player, String key) {
        if (player != null) {
            player.displayClientMessage(Component.translatable(key), true);
        }
    }

    /** 叉车被移除时把所载整托掉出来（守恒）。 */
    public void dropUnit() {
        if (unit == null || !(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        var stack = unit.copy();
        unit = null;
        syncCargo();
        var item = new ItemEntity(serverLevel, getX(), getY() + 0.5D, getZ(), stack);
        serverLevel.addFreshEntity(item);
    }

    /** 可被客户端射线选中（右键骑乘/上下架、左键回收）。 */
    @Override
    public boolean isPickable() {
        return true;
    }

    /** 玩家左键敲拆回收叉车；骑乘自身时禁止误拆，所载整托一律守恒掉落。 */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.isRemoved()) {
            return true;
        }
        if (this.level().isClientSide) {
            return !(source.getEntity() instanceof Player p && this.hasPassenger(p));
        }
        if (this.isInvulnerableTo(source)) {
            return false;
        }
        if (!(source.getEntity() instanceof Player player) || this.hasPassenger(player)) {
            return false;
        }
        this.markHurt();
        dropUnit();
        if (!player.isCreative() && this.level() instanceof ServerLevel serverLevel) {
            ItemEntity drop = new ItemEntity(
                    serverLevel, getX(), getY() + 0.4D, getZ(),
                    new ItemStack(MiStorageBlocks.FORKLIFT_SPAWN_ITEM.get()));
            serverLevel.addFreshEntity(drop);
        }
        this.discard();
        return true;
    }

    /**
     * 玩家右键叉车：
     * <ul>
     *   <li>普通右键：骑乘驾驶（汽车式 W/S/A/D，R 取放、V 升降门架）；</li>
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
            if (player.startRiding(this, true)) {
                notifyAction(player, "message.mi_storage.forklift.controls");
                return InteractionResult.CONSUME;
            }
            return InteractionResult.PASS;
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

    /** 相邻面搜索顺序：先玩家朝向侧，再左右 / 背面 / 上下。 */
    private static Direction[] searchOrder(Player player) {
        Direction facing = Direction.fromYRot(player.getYRot());
        return new Direction[]{
                facing, facing.getClockWise(), facing.getCounterClockWise(),
                facing.getOpposite(), Direction.UP, Direction.DOWN
        };
    }

    /** 放置前检查：空位不能被玩家/生物占着，机器/货架等方块位不受此限。 */
    private boolean canPlaceInto(ServerLevel level, BlockPos pos) {
        if (!level.isInWorldBounds(pos) || !level.isLoaded(pos)) {
            return false;
        }
        if (!level.getBlockState(pos).canBeReplaced()) {
            return true;
        }
        return level.getEntitiesOfClass(Entity.class, new AABB(pos),
                e -> e != this && !e.isSpectator() && !(e instanceof ItemEntity)).isEmpty();
    }

    // ---------------- 汽车式骑乘驾驶与物理 ----------------

    /** 设置驾驶输入（油门 throttle 与转向 steer 均夹在 -1..1）。 */
    public void setDrivingInput(float throttle, float steer) {
        this.inputThrottle = Mth.clamp(throttle, -1.0F, 1.0F);
        this.inputSteer = Mth.clamp(steer, -1.0F, 1.0F);
    }

    public double forwardSpeed() {
        return forwardSpeed;
    }

    @Override
    @Nullable
    public LivingEntity getControllingPassenger() {
        return getFirstPassenger() instanceof LivingEntity living ? living : null;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return this.getPassengers().isEmpty();
    }

    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (this.getPassengers().isEmpty()) {
            this.inputThrottle = 0.0F;
            this.inputSteer = 0.0F;
            this.forwardSpeed = 0.0D;
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        }
    }

    @Override
    protected void positionRider(Entity passenger, MoveFunction moveFunction) {
        if (!this.hasPassenger(passenger)) {
            return;
        }
        moveFunction.accept(passenger, this.getX(), this.getY() + 0.62D, this.getZ());
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        this.lerpX = x;
        this.lerpY = y;
        this.lerpZ = z;
        this.lerpYRot = yRot;
        this.lerpXRot = xRot;
        this.lerpSteps = Math.max(1, steps);
    }

    private void tickLerp() {
        if (this.lerpSteps <= 0) {
            return;
        }
        double nx = this.getX() + (this.lerpX - this.getX()) / (double) this.lerpSteps;
        double ny = this.getY() + (this.lerpY - this.getY()) / (double) this.lerpSteps;
        double nz = this.getZ() + (this.lerpZ - this.getZ()) / (double) this.lerpSteps;
        double dyaw = Mth.wrapDegrees(this.lerpYRot - (double) this.getYRot());
        float nyRot = this.getYRot() + (float) dyaw / (float) this.lerpSteps;
        float nxRot = this.getXRot() + (float) (this.lerpXRot - (double) this.getXRot()) / (float) this.lerpSteps;
        this.lerpSteps--;
        this.setPos(nx, ny, nz);
        this.setRot(nyRot, nxRot);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            prevRenderLiftHeight = renderLiftHeight;
            renderLiftHeight += (targetLiftHeight() - renderLiftHeight) * 0.25F;
            if (isControlledByLocalInstance()) {
                this.lerpSteps = 0;
                stepDriving();
            } else {
                tickLerp();
            }
            return;
        }
        // 真人玩家骑乘时由客户端预测 + 原版 ServerboundMoveVehiclePacket 同步位置，避免服务端重复位移
        if (getControllingPassenger() instanceof ServerPlayer sp && sp.connection != null) {
            return;
        }
        if (getControllingPassenger() == null) {
            inputThrottle = 0.0F;
            inputSteer = 0.0F;
        }
        stepDriving();
    }

    private void stepDriving() {
        // 1. 油门 / 刹车 / 滑行速度积分
        if (inputThrottle > 0.01F) {
            if (forwardSpeed < 0.0D) {
                forwardSpeed = Math.min(0.0D, forwardSpeed + BRAKE_DECEL_PER_TICK);
            } else {
                forwardSpeed = Math.min(MAX_FORWARD_SPEED, forwardSpeed + ACCEL_PER_TICK * inputThrottle);
            }
        } else if (inputThrottle < -0.01F) {
            if (forwardSpeed > 0.0D) {
                forwardSpeed = Math.max(0.0D, forwardSpeed - BRAKE_DECEL_PER_TICK);
            } else {
                forwardSpeed = Math.max(-MAX_REVERSE_SPEED, forwardSpeed + REVERSE_ACCEL_PER_TICK * inputThrottle);
            }
        } else {
            if (forwardSpeed > 0.0D) {
                forwardSpeed = Math.max(0.0D, forwardSpeed - COAST_DECEL_PER_TICK);
            } else if (forwardSpeed < 0.0D) {
                forwardSpeed = Math.min(0.0D, forwardSpeed + COAST_DECEL_PER_TICK);
            }
        }

        // 2. 汽车式转向：不读鼠标视角；A(steer=+1) 左转减小 yRot，D(steer=-1) 右转增大 yRot；倒车反向转向
        if (Math.abs(inputSteer) > 0.01F) {
            float dir = forwardSpeed < -0.01D ? 1.0F : -1.0F;
            float deltaYaw = dir * inputSteer * TURN_SPEED_DEG;
            this.setYRot(this.getYRot() + deltaYaw);
            if (getControllingPassenger() instanceof LivingEntity rider) {
                rider.setYRot(rider.getYRot() + deltaYaw);
                rider.setYHeadRot(rider.getYHeadRot() + deltaYaw);
            }
        }

        // 3. 沿车头自身朝向位移 + 重力 + 真实方块碰撞（含 maxUpStep=0.6 爬半砖）
        Vec3 heading = Vec3.directionFromRotation(0.0F, this.getYRot());
        double vy = this.isNoGravity() ? 0.0D : Math.max(-0.98D, this.getDeltaMovement().y - GRAVITY);
        this.setDeltaMovement(heading.x * forwardSpeed, vy, heading.z * forwardSpeed);
        this.move(MoverType.SELF, this.getDeltaMovement());
        if (this.horizontalCollision) {
            forwardSpeed = 0.0D;
        }
        if (this.onGround() || this.verticalCollision) {
            Vec3 m = this.getDeltaMovement();
            this.setDeltaMovement(m.x, 0.0D, m.z);
        }
    }

    /** 被移除时掉出所载整托（守恒；UNLOADED_TO_CHUNK 不掉防复制）。 */
    @Override
    public void remove(Entity.RemovalReason reason) {
        if (reason.shouldDestroy()) {
            dropUnit();
        }
        super.remove(reason);
    }

    /** 诊断用：把 canAddPassenger 暴露给测试（原方法是 protected）。 */
    public boolean debugCanAddPassenger(Entity passenger) {
        return this.canAddPassenger(passenger);
    }

    // ---------------- 存读档 ----------------

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (unit != null) {
            tag.put(TAG_UNIT, unit.save(this.level().registryAccess()));
        }
        if (mastLevel != 0) {
            tag.putInt(TAG_MAST_LEVEL, mastLevel);
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        unit = tag.contains(TAG_UNIT)
                ? ItemStack.parseOptional(this.level().registryAccess(), tag.getCompound(TAG_UNIT))
                : null;
        if (unit != null && unit.isEmpty()) {
            unit = null;
        }
        mastLevel = tag.contains(TAG_MAST_LEVEL) ? Mth.clamp(tag.getInt(TAG_MAST_LEVEL), 0, MAX_MAST_LEVEL) : 0;
        entityData.set(DATA_MAST_LEVEL, mastLevel);
        syncCargo();
    }
}
