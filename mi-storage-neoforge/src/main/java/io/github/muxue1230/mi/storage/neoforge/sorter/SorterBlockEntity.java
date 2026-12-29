package io.github.muxue1230.mi.storage.neoforge.sorter;

import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.port.ItemEndpoint;
import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.MiStorageConfig;
import io.github.muxue1230.mi.storage.neoforge.drop.QueuedDrops;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import io.github.muxue1230.mi.storage.neoforge.port.AccessPortBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.roller.RollerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/**
 * 分拣器方块实体：持 1 个整托单元 + progress + 三条输出规则。
 *
 * <p>输出面：{@code 0 = 直前(facing)}、{@code 1 = 左(facing 逆时针)}、{@code 2 = 右(facing 顺时针)}。
 * 每面一条规则，格式：</p>
 * <ul>
 *   <li>{@code label:<子串>} —— 托盘标签包含该子串</li>
 *   <li>{@code item:<命名空间:id>} —— 托盘物品 id 相等</li>
 *   <li>空串 —— 该面无规则</li>
 * </ul>
 *
 * <p>评估顺序 0→1→2，命中即走那个面；无命中走**直前**（默认）。
 * 目标面邻接的辊筒/存取口满了就 hold（progress 封顶 1.0，不丢单元）。</p>
 */
public class SorterBlockEntity extends BlockEntity implements ItemEndpoint, ControlPoint, DataPointProvider {
    private static final String TAG_UNIT = "unit";
    private static final String TAG_PROGRESS = "progress";
    private static final String TAG_RULES = "rules";
    private static final String TAG_LABEL = "label";

    public static final int FACE_STRAIGHT = 0;
    public static final int FACE_LEFT = 1;
    public static final int FACE_RIGHT = 2;

    @Nullable
    private ItemStack unit;
    private double progress;
    private final String[] rules = {"", "", ""};
    private String label = "";
    /** 内容是否已处理，避免 playerWillDestroy 与 onRemove 双掉（或创造模式误掉）。 */
    private boolean contentsDropped;

    public SorterBlockEntity(BlockPos pos, BlockState state) {
        super(MiStorageBlockEntities.SORTER.get(), pos, state);
    }

    // ---------------- 状态 ----------------

    @Nullable
    public ItemStack unit() {
        return unit == null ? null : unit.copy();
    }

    public boolean isEmpty() {
        return unit == null;
    }

    public double progress() {
        return progress;
    }

    public Direction facing() {
        return getBlockState().getValue(HorizontalDirectionalBlock.FACING);
    }

    // ---------------- 规则 ----------------

    public String rule(int face) {
        return rules[clampFace(face)];
    }

    /** 设一条输出面的规则；空串表示该面无规则。 */
    public void setRule(int face, String rule) {
        rules[clampFace(face)] = rule == null ? "" : rule;
        setChanged();
        syncToClient();
    }

    private void syncToClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    private static int clampFace(int face) {
        return face < 0 || face > 2 ? FACE_STRAIGHT : face;
    }

    /** 输出面 → 世界方向。 */
    public Direction outputDirection(int face) {
        Direction facing = facing();
        return switch (clampFace(face)) {
            case FACE_LEFT -> facing.getCounterClockWise();
            case FACE_RIGHT -> facing.getClockWise();
            default -> facing;
        };
    }

    /** 规则字符串 ↔ 单元是否匹配。 */
    public boolean matches(String rule, @Nullable PalletRecord record) {
        if (rule == null || rule.isEmpty() || record == null) {
            return false;
        }
        if (rule.startsWith("label:")) {
            return record.label() != null && record.label().contains(rule.substring("label:".length()));
        }
        if (rule.startsWith("item:")) {
            String id = BuiltInRegistries.ITEM.getKey(record.item()).toString();
            return id.equals(rule.substring("item:".length()));
        }
        return false;
    }

    /** 评估该单元走哪个输出面；无命中返回直前。 */
    public int routeFace(@Nullable PalletRecord record) {
        for (int face = 0; face <= 2; face++) {
            if (matches(rules[face], record)) {
                return face;
            }
        }
        return FACE_STRAIGHT;
    }

    // ---------------- ItemEndpoint ----------------

    /** 只收整单元：必须带 pallet_id；槽已满则整份退回。 */
    @Override
    public ItemStack insert(ItemStack stack, boolean simulate) {
        if (stack.isEmpty() || PalletItem.palletId(stack) == null) {
            return stack;
        }
        if (unit != null) {
            return stack;
        }
        if (!simulate) {
            unit = stack.copyWithCount(1);
            progress = 0;
            setChanged();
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
            progress = 0;
            setChanged();
        }
        return out;
    }

    @Override
    public int count(Predicate<ItemStack> filter) {
        return unit != null && filter.test(unit) ? 1 : 0;
    }

    // ---------------- tick ----------------

    public void serverTick() {
        if (!(getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (unit == null) {
            return;
        }
        progress = Math.min(1.0D, progress + MiStorageConfig.sorterBlocksPerTick());
        if (progress < 1.0D) {
            return;
        }
        if (tryPushForward(level)) {
            unit = null;
            progress = 0.0D;
            setChanged();
        }
        // 推不动就 hold：progress 封顶 1.0，单元留在槽里
    }

    private boolean tryPushForward(ServerLevel level) {
        // 路由按当前单元的托盘记录评估（标签 / 物品 id）
        java.util.UUID id = PalletItem.palletId(unit);
        PalletRecord record = id == null ? null : PalletRegistry.get(level).get(id);
        Direction target = outputDirection(routeFace(record));

        BlockEntity be = level.getBlockEntity(worldPosition.relative(target));
        if (be instanceof RollerBlockEntity next) {
            return next.insert(unit.copy(), false).isEmpty();
        }
        if (be instanceof AccessPortBlockEntity port) {
            return port.insert(unit.copy(), false).isEmpty();
        }
        if (be instanceof SorterBlockEntity nextSorter) {
            return nextSorter.insert(unit.copy(), false).isEmpty();
        }
        if (be instanceof io.github.muxue1230.mi.storage.neoforge.weigh.WeighScaleBlockEntity nextScale) {
            return nextScale.insert(unit.copy(), false).isEmpty();
        }
        if (be instanceof io.github.muxue1230.mi.storage.neoforge.scan.ScanGateBlockEntity nextGate) {
            return nextGate.insert(unit.copy(), false).isEmpty();
        }
        return false;
    }

    // ---------------- 拆除掉落 ----------------

    /** 标记内容已处理（创造模式破坏不掉内容时调用，避免 onRemove 兜底再掉）。 */
    public void markContentsDropped() {
        contentsDropped = true;
    }

    /** 拆除时把槽里的整托掉落（分 tick 队列），保证单元守恒。 */
    public void dropContents(Level level, BlockPos pos) {
        if (contentsDropped) {
            return;
        }
        contentsDropped = true;
        if (unit == null) {
            return;
        }
        QueuedDrops.drop(level, pos, unit);
        unit = null;
        progress = 0.0D;
        setChanged();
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
        syncToClient();
    }

    /** 数据网络读数：是否有整托、当前推进进度。 */
    /** PLC/基础控制器读键：LOADED / OCCUPIED（0/1）、PROGRESS（0–1）。 */
    @Override
    public double readControl(String key) {
        String name = key == null ? "" : key.toUpperCase(java.util.Locale.ROOT);
        return switch (name) {
            case "LOADED", "OCCUPIED" -> isEmpty() ? 0.0 : 1.0;
            case "PROGRESS" -> progress;
            default -> 0.0;
        };
    }

    @Override
    public void writeDataPoints(DataPointSink sink) {
        sink.put("loaded", !isEmpty());
        sink.put("progress", progress);
    }

    // ---------------- 存读档 ----------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (unit != null) {
            tag.put(TAG_UNIT, unit.save(registries));
        }
        tag.putDouble(TAG_PROGRESS, progress);
        ListTag ruleTag = new ListTag();
        for (String rule : rules) {
            ruleTag.add(StringTag.valueOf(rule));
        }
        tag.put(TAG_RULES, ruleTag);
        tag.putString(TAG_LABEL, label);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        unit = tag.contains(TAG_UNIT) ? ItemStack.parseOptional(registries, tag.getCompound(TAG_UNIT)) : null;
        if (unit != null && unit.isEmpty()) {
            unit = null;
        }
        progress = tag.getDouble(TAG_PROGRESS);
        ListTag ruleTag = tag.getList(TAG_RULES, Tag.TAG_STRING);
        for (int i = 0; i < 3 && i < ruleTag.size(); i++) {
            rules[i] = ruleTag.getString(i);
        }
        label = tag.getString(TAG_LABEL);
    }

    // ---------------- 客户端同步（规则/标签供 GUI 显示） ----------------

    @Override
    public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }
}
