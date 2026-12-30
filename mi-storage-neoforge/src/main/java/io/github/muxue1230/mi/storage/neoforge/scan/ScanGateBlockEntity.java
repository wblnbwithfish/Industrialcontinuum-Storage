package io.github.muxue1230.mi.storage.neoforge.scan;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.plc.PlcEvent;
import io.github.muxue1230.mi.api.port.ItemEndpoint;
import io.github.muxue1230.mi.storage.data.PalletRecord;
import io.github.muxue1230.mi.storage.data.PalletRegistry;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlockEntities;
import io.github.muxue1230.mi.storage.neoforge.drop.QueuedDrops;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Predicate;

/**
 * 扫描门方块实体（S1-3b）：单元可停留其上，读标签/物品出数据点，命中过滤发红石脉冲。
 *
 * <p>过滤规则与分拣器同格式：{@code label:<子串>} / {@code item:<namespace:id>} / 空 = 不过滤。</p>
 *
 * <p><b>红石脉冲是边沿触发的</b>：只有**新到达**的单元命中过滤时才拉高，持续
 * {@link #PULSE_TICKS} tick 后回落。这样单元停在门上不会一直亮（否则就不会是「脉冲」）。</p>
 *
 * <p>数据点：{@code label}（托盘标签）、{@code item}（物品 id 字符串）。空台都为空串。</p>
 */
public class ScanGateBlockEntity extends BlockEntity implements ItemEndpoint, DataPointProvider, ControlPoint {
    public static final int PULSE_TICKS = 4;
    /** PLC 自定义设备事件码：扫描门命中过滤规则（避开保留的 1=入库 / 2=出库）。 */
    public static final int EVENT_SCAN_MATCH = 10;

    private static final String TAG_UNIT = "unit";
    private static final String TAG_FILTER = "filter";
    private static final String TAG_PULSE = "pulse";
    private static final String TAG_LABEL = "label";
    private static final String TAG_DISPLAY_ITEM = "DisplayItem";
    private static final String TAG_DISPLAY_FILL = "DisplayFill";

    @Nullable
    private ItemStack unit;
    private String filter = "";
    private int pulseTicks;
    private String label = "";
    /** 内容是否已处理，避免 playerWillDestroy 与 onRemove 双掉（或创造模式误掉）。 */
    private boolean contentsDropped;

    /** 仅客户端渲染用的瞬态显示字段（永不写入磁盘存档）。 */
    @Nullable
    private ResourceLocation displayItemId;
    private float displayFill;

    public ScanGateBlockEntity(BlockPos pos, BlockState state) {
        super(MiStorageBlockEntities.SCAN_GATE.get(), pos, state);
    }

    @Nullable
    public ItemStack unit() {
        return unit == null ? null : unit.copy();
    }

    public boolean isEmpty() {
        return unit == null;
    }

    public String filter() {
        return filter;
    }

    @Nullable
    public ResourceLocation displayItemId() {
        return displayItemId;
    }

    public float displayFill() {
        return displayFill;
    }

    /** 规则格式与分拣器一致；空串表示不过滤。 */
    public void setFilter(String value) {
        this.filter = value == null ? "" : value;
        setChanged();
        syncToClient();
    }

    /** 过滤规则变化后通知客户端（更新包带完整存档标签，GUI 打开时能显示当前规则）。 */
    private void syncToClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    // ---------------- 读数 ----------------

    @Nullable
    public PalletRecord record() {
        if (unit == null || !(getLevel() instanceof ServerLevel level)) {
            return null;
        }
        UUID id = PalletItem.palletId(unit);
        return id == null ? null : PalletRegistry.get(level).get(id);
    }

    /** 规则匹配（label 子串 / item id）。空规则视为不过滤 → 视为不命中（脉冲只在有规则时发）。 */
    public boolean matchesFilter(@Nullable PalletRecord record) {
        if (filter.isEmpty() || record == null) {
            return false;
        }
        if (filter.startsWith("label:")) {
            return record.label() != null && record.label().contains(filter.substring("label:".length()));
        }
        if (filter.startsWith("item:")) {
            return BuiltInRegistries.ITEM.getKey(record.item()).toString()
                    .equals(filter.substring("item:".length()));
        }
        return false;
    }

    /** 红石输出：脉冲期间 15，否则 0。 */
    public int redstoneStrength() {
        return pulseTicks > 0 ? 15 : 0;
    }

    public int pulseTicks() {
        return pulseTicks;
    }

    // ---------------- DataPointProvider ----------------

    /** PLC/基础控制器读键：LOADED / OCCUPIED（0/1）、PULSE（剩余脉冲 tick）、REDSTONE（0/15）、MATCHED（0/1）。 */
    @Override
    public double readControl(String key) {
        String name = key == null ? "" : key.toUpperCase(java.util.Locale.ROOT);
        return switch (name) {
            case "LOADED", "OCCUPIED" -> isEmpty() ? 0.0 : 1.0;
            case "PULSE" -> pulseTicks;
            case "REDSTONE" -> redstoneStrength();
            case "MATCHED" -> matchesFilter(record()) ? 1.0 : 0.0;
            default -> 0.0;
        };
    }

    @Override
    public void writeDataPoints(DataPointSink sink) {
        PalletRecord record = record();
        sink.put("label", record == null || record.label() == null ? "" : record.label());
        sink.put("item", record == null ? ""
                : BuiltInRegistries.ITEM.getKey(record.item()).toString());
        sink.put("loaded", !isEmpty());
        sink.put("matched", matchesFilter(record()));
        sink.put("pulse", pulseTicks);
        sink.put("redstone", redstoneStrength());
    }

    // ---------------- ItemEndpoint ----------------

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
            // 边沿触发：新到达且命中才拉高脉冲并推送 PLC 设备事件
            PalletRecord rec = record();
            if (matchesFilter(rec)) {
                pulseTicks = PULSE_TICKS;
                if (getLevel() instanceof ServerLevel serverLevel && MiApi.plc() != null) {
                    int itemId = BuiltInRegistries.ITEM.getId(rec.item());
                    MiApi.plc().postEvent(new PlcEvent(serverLevel, worldPosition,
                            EVENT_SCAN_MATCH, rec.count(), Math.max(0, itemId)));
                }
            }
            setChanged();
            syncToClient();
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
            setChanged();
            syncToClient();
        }
        return out;
    }

    @Override
    public int count(Predicate<ItemStack> filter) {
        return unit != null && filter.test(unit) ? 1 : 0;
    }

    // ---------------- tick ----------------

    public void serverTick() {
        if (pulseTicks > 0) {
            pulseTicks--;
            setChanged();
            if (pulseTicks == 0) {
                syncToClient();
            }
        }
    }

    // ---------------- 拆除掉落 ----------------

    /** 标记内容已处理（创造模式破坏不掉内容时调用，避免 onRemove 兜底再掉）。 */
    public void markContentsDropped() {
        contentsDropped = true;
    }

    /** 拆除时把门上的整托掉落（分 tick 队列），保证单元守恒。 */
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
        pulseTicks = 0;
        setChanged();
        syncToClient();
    }

    // ---------------- DataLabeled ----------------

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

    // ---------------- 存读档 ----------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (unit != null) {
            tag.put(TAG_UNIT, unit.save(registries));
        }
        tag.putString(TAG_FILTER, filter);
        tag.putInt(TAG_PULSE, pulseTicks);
        tag.putString(TAG_LABEL, label);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains(TAG_UNIT)) {
            unit = ItemStack.parseOptional(registries, tag.getCompound(TAG_UNIT));
            if (unit != null && unit.isEmpty()) {
                unit = null;
            }
        } else if (tag.contains(TAG_FILTER) || tag.contains(TAG_PULSE)) {
            unit = null;
        }
        if (tag.contains(TAG_FILTER)) {
            filter = tag.getString(TAG_FILTER);
        }
        if (tag.contains(TAG_PULSE)) {
            pulseTicks = tag.getInt(TAG_PULSE);
        }
        if (tag.contains(TAG_LABEL)) {
            label = tag.getString(TAG_LABEL);
        }
    }

    // ---------------- 客户端同步（过滤规则/货物供 GUI 与世界渲染） ----------------

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt,
                             HolderLookup.Provider lookupProvider) {
        CompoundTag tag = pkt.getTag();
        if (tag != null) {
            handleUpdateTag(tag, lookupProvider);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (unit != null && !unit.isEmpty()) {
            tag.put(TAG_UNIT, unit.save(registries));
        }
        tag.putString(TAG_FILTER, filter);
        tag.putInt(TAG_PULSE, pulseTicks);
        if (!label.isEmpty()) {
            tag.putString(TAG_LABEL, label);
        }
        writeDisplayFields(tag);
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider lookupProvider) {
        unit = tag.contains(TAG_UNIT) ? ItemStack.parseOptional(lookupProvider, tag.getCompound(TAG_UNIT)) : null;
        if (unit != null && unit.isEmpty()) {
            unit = null;
        }
        if (tag.contains(TAG_FILTER)) {
            filter = tag.getString(TAG_FILTER);
        }
        if (tag.contains(TAG_PULSE)) {
            pulseTicks = tag.getInt(TAG_PULSE);
        }
        this.label = tag.contains(TAG_LABEL) ? tag.getString(TAG_LABEL) : "";
        displayItemId = tag.contains(TAG_DISPLAY_ITEM)
                ? ResourceLocation.tryParse(tag.getString(TAG_DISPLAY_ITEM))
                : null;
        displayFill = tag.contains(TAG_DISPLAY_FILL)
                ? Math.min(1.0F, Math.max(0.0F, tag.getFloat(TAG_DISPLAY_FILL)))
                : 0.0F;
    }

    private void writeDisplayFields(CompoundTag tag) {
        if (unit != null && !unit.isEmpty() && level instanceof ServerLevel serverLevel) {
            UUID id = PalletItem.palletId(unit);
            PalletRecord rec = id == null ? null : PalletRegistry.get(serverLevel).get(id);
            if (rec != null && rec.count() > 0 && rec.item() != null && rec.item() != Items.AIR) {
                tag.putString(TAG_DISPLAY_ITEM, BuiltInRegistries.ITEM.getKey(rec.item()).toString());
                int cap = Math.max(1, rec.effectiveCapacityStacks()
                        * Math.max(1, new ItemStack(rec.item()).getMaxStackSize()));
                tag.putFloat(TAG_DISPLAY_FILL, Math.min(1.0F, Math.max(0.0F, rec.count() / (float) cap)));
                return;
            }
        }
        tag.putFloat(TAG_DISPLAY_FILL, 0.0F);
    }
}
