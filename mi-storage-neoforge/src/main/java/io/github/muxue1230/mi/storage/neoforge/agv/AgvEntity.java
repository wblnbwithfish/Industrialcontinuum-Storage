package io.github.muxue1230.mi.storage.neoforge.agv;

import io.github.muxue1230.mi.api.port.ItemEndpoint;
import io.github.muxue1230.mi.storage.logic.Agv;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.MiStorageEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Predicate;

/**
 * AGV（S3）：实体 + 地面导引标记；路线任务由 PLC 下达（{@code mi_storage:agv_dispatch}）。
 *
 * <p>纯逻辑在 {@link Agv}（网格轴向路线、每 tick 1 格、单堆载货 64 件、仅停稳可装卸）；
 * 本类把逻辑坐标同步到实体位置，并实现 {@link ItemEndpoint} 供装卸、存读档与拆除掉落。
 * 渲染器同叉车：{@code AgvRenderer} 用占位贴图贴一个扁平长方体（世界里看得见），真模型留待美术 pass。</p>
 */
public class AgvEntity extends Entity implements ItemEndpoint {
    /** PLC 派发时搜索最近 AGV 的半径（格）。 */
    public static final double DISPATCH_RADIUS = 32.0D;

    private static final EntityDataAccessor<ItemStack> DATA_CARGO =
            SynchedEntityData.defineId(AgvEntity.class, EntityDataSerializers.ITEM_STACK);

    private final Agv agv = new Agv(0, 0);
    private boolean initialized;

    public AgvEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public AgvEntity(Level level, double x, double y, double z) {
        this(MiStorageEntities.AGV.get(), level);
        setPos(x, y, z);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_CARGO, ItemStack.EMPTY);
    }

    public ItemStack clientCargo() {
        ItemStack cargo = entityData.get(DATA_CARGO);
        return cargo == null ? ItemStack.EMPTY : cargo;
    }

    private void syncCargo() {
        ItemStack cargo = agv.cargoEmpty() ? ItemStack.EMPTY : agv.cargo().copy();
        entityData.set(DATA_CARGO, cargo == null ? ItemStack.EMPTY : cargo);
    }

    public Agv agv() {
        ensureInitialized();
        return agv;
    }

    private void ensureInitialized() {
        if (!initialized) {
            BlockPos bp = blockPosition();
            agv.setPosition(bp.getX(), bp.getZ());
            initialized = true;
            syncPosition();
        }
    }

    private void syncPosition() {
        setPos(agv.x() + 0.5D, getY(), agv.z() + 0.5D);
    }

    /** 下达路线任务（航点 {@code (x,z)} 列表，相邻航点须同 x 或同 z）。 */
    public void assignRoute(List<int[]> waypoints) {
        ensureInitialized();
        agv.assignRoute(waypoints);
        syncPosition();
    }

    /** PLC 派发：找最近 AGV，目标格地面需有导引标记，按 L 形轴向路线下达。 */
    public static int dispatchNearest(ServerLevel level, BlockPos from, int targetX, int targetZ) {
        List<AgvEntity> candidates = level.getEntitiesOfClass(AgvEntity.class,
                new AABB(from).inflate(DISPATCH_RADIUS), Entity::isAlive);
        if (candidates.isEmpty()) {
            return 0;
        }
        AgvEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (AgvEntity candidate : candidates) {
            candidate.ensureInitialized();
            double dist = candidate.distanceToSqr(from.getX() + 0.5D, from.getY() + 0.5D, from.getZ() + 0.5D);
            if (dist < bestDist) {
                bestDist = dist;
                best = candidate;
            }
        }
        if (best == null) {
            return 0;
        }
        BlockPos targetFloor = new BlockPos(targetX, best.blockPosition().getY() - 1, targetZ);
        if (!level.isInWorldBounds(targetFloor) || !level.isLoaded(targetFloor)
                || !level.getBlockState(targetFloor).is(MiStorageBlocks.GUIDE_MARKER.get())) {
            return 0;
        }
        int ax = best.agv.x();
        int az = best.agv.z();
        best.assignRoute(List.of(new int[]{ax, targetZ}, new int[]{targetX, targetZ}));
        return best.getId();
    }

    // ---------------- ItemEndpoint（仅停稳时可装卸） ----------------

    @Override
    public ItemStack insert(ItemStack stack, boolean simulate) {
        ensureInitialized();
        ItemStack remainder = agv.load(stack, simulate);
        if (!simulate && (stack == null ? 0 : stack.getCount()) != (remainder == null ? 0 : remainder.getCount())) {
            syncCargo();
        }
        return remainder;
    }

    @Override
    public ItemStack extract(Predicate<ItemStack> filter, int maxCount, boolean simulate) {
        ensureInitialized();
        if (agv.cargoEmpty()) {
            return ItemStack.EMPTY;
        }
        if (filter != null && !filter.test(agv.cargo())) {
            return ItemStack.EMPTY;
        }
        ItemStack out = agv.unload(maxCount, simulate);
        if (!simulate && !out.isEmpty()) {
            syncCargo();
        }
        return out;
    }

    @Override
    public int count(Predicate<ItemStack> filter) {
        ensureInitialized();
        if (agv.cargoEmpty()) {
            return 0;
        }
        return filter == null || filter.test(agv.cargo()) ? agv.cargo().getCount() : 0;
    }

    @Override
    public ItemStack getPickResult() {
        return new ItemStack(MiStorageBlocks.AGV_SPAWN_ITEM.get());
    }

    /** 玩家左键敲拆回收 AGV：生存模式返还生成物品，无论模式或是否行驶中所载货物一律守恒掉落。 */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.isRemoved() || this.level().isClientSide) {
            return true;
        }
        if (this.isInvulnerableTo(source)) {
            return false;
        }
        if (!(source.getEntity() instanceof Player player)) {
            return false;
        }
        this.markHurt();
        dropCargo();
        if (!player.isCreative() && this.level() instanceof ServerLevel serverLevel) {
            ItemEntity drop = new ItemEntity(
                    serverLevel, getX(), getY() + 0.4D, getZ(),
                    new ItemStack(MiStorageBlocks.AGV_SPAWN_ITEM.get()));
            serverLevel.addFreshEntity(drop);
        }
        this.discard();
        return true;
    }

    /** 拆除/破坏时把所载货物守恒掉出（无论是否行驶中）。 */
    public void dropCargo() {
        if (level().isClientSide || agv.cargoEmpty()) {
            return;
        }
        ItemStack stack = agv.drainCargoForDrop();
        syncCargo();
        if (!stack.isEmpty() && level() instanceof ServerLevel serverLevel) {
            ItemEntity item = new ItemEntity(serverLevel, getX(), getY() + 0.5D, getZ(), stack);
            serverLevel.addFreshEntity(item);
        }
    }

    // ---------------- 玩家交互（人工装卸） ----------------

    /** 可被客户端射线选中（原版 {@code Entity} 默认 false，否则右键/左键点不到）。 */
    @Override
    public boolean isPickable() {
        return true;
    }

    /**
     * 玩家右键 AGV：
     * <ul>
     *   <li>手持物品：停稳时装货（单堆同物品，容量 64，不超过物品堆叠上限）；</li>
     *   <li>空手：停稳时把载货卸进背包（背包满则掉在车旁）。</li>
     * </ul>
     * 行驶中一律不装卸（返回 PASS，不改载货/手持）。
     */
    @Override
    public net.minecraft.world.InteractionResult interact(Player player,
                                                         net.minecraft.world.InteractionHand hand) {
        if (!(this.level() instanceof ServerLevel)) {
            ItemStack held = player.getItemInHand(hand);
            return !held.isEmpty() || !clientCargo().isEmpty()
                    ? net.minecraft.world.InteractionResult.SUCCESS
                    : net.minecraft.world.InteractionResult.PASS;
        }
        ensureInitialized();
        ItemStack held = player.getItemInHand(hand);
        if (!held.isEmpty()) {
            ItemStack remainder = agv.load(held, false);
            if (remainder.getCount() == held.getCount()) {
                return net.minecraft.world.InteractionResult.PASS; // 没装进去：行驶中 / 已满 / 异种
            }
            player.setItemInHand(hand, remainder);
            syncCargo();
            return net.minecraft.world.InteractionResult.CONSUME;
        }
        ItemStack out = agv.unload(Agv.CARGO_CAPACITY, false);
        if (out.isEmpty()) {
            return net.minecraft.world.InteractionResult.PASS;
        }
        syncCargo();
        if (!player.getInventory().add(out) && !out.isEmpty()) {
            player.drop(out, false);
        }
        return net.minecraft.world.InteractionResult.CONSUME;
    }

    // ---------------- tick / 掉落 / 存读档 ----------------

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            return;
        }
        ensureInitialized();
        int prevX = agv.x();
        int prevZ = agv.z();
        if (agv.tick()) {
            int dx = agv.x() - prevX;
            int dz = agv.z() - prevZ;
            if (dx != 0 || dz != 0) {
                float yaw = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
                this.setYRot(yaw);
            }
            syncPosition();
        }
    }

    @Override
    public void remove(Entity.RemovalReason reason) {
        if (reason.shouldDestroy()) {
            dropCargo();
        }
        super.remove(reason);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        ensureInitialized();
        tag.put("agv", agv.save(this.level().registryAccess()));
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("agv")) {
            agv.load(tag.getCompound("agv"), this.level().registryAccess());
        }
        initialized = true;
        syncPosition();
        syncCargo();
    }
}
