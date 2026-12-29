package io.github.muxue1230.mi.storage.data;

import io.github.muxue1230.mi.storage.logic.LabelText;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 库位数据库（每个维度一份）：把带标签的仓库登记成「标签 → 控制器坐标」的目录。
 *
 * <p>只存元数据（坐标 / 标签 / 容量），库存本身仍以控制器里的
 * {@link RackStorage}（库位索引 + 汇总表 + 登记簿）为准，避免两份库存不同步。
 * PLC 的 {@code mi_storage:loc_*} 指令可按标签或坐标解析目标仓库。</p>
 *
 * <p>标签清洗沿用 {@link LabelText}（去控制字符、截断 64 字符）；
 * 同一标签对应多个仓库时，最后登记（最近更新）的那个生效。</p>
 */
public final class WarehouseDirectory extends SavedData {
    public static final String DATA_NAME = "mi_storage_warehouses";

    /** 一条仓库登记：控制器坐标、标签、库位容量。 */
    public record Entry(BlockPos pos, String label, int slots) {}

    private final Map<BlockPos, Entry> entries = new LinkedHashMap<>();

    public WarehouseDirectory() {}

    public static WarehouseDirectory get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(WarehouseDirectory::new, WarehouseDirectory::load, DataFixTypes.LEVEL),
                DATA_NAME);
    }

    /** 登记或更新一个仓库；标签为空表示该仓库没有名字（仍可按坐标访问）。 */
    public void register(BlockPos pos, String label, int slots) {
        if (pos == null) {
            throw new IllegalArgumentException("pos 不能为 null");
        }
        BlockPos key = pos.immutable();
        Entry updated = new Entry(key, LabelText.sanitize(label), Math.max(0, slots));
        Entry existing = entries.get(key);
        if (updated.equals(existing)) {
            return;
        }
        // 先删再放：让 LinkedHashMap 的顺序反映「最近登记/更新」
        entries.remove(key);
        entries.put(key, updated);
        setDirty();
    }

    public boolean unregister(BlockPos pos) {
        if (entries.remove(pos) != null) {
            setDirty();
            return true;
        }
        return false;
    }

    public Entry entry(BlockPos pos) {
        return entries.get(pos);
    }

    /** 按标签找仓库；多个同名时返回最近登记的那个。 */
    public Optional<BlockPos> findByLabel(String label) {
        List<Entry> matches = findAllByLabel(label);
        return matches.isEmpty() ? Optional.empty() : Optional.of(matches.get(0).pos());
    }

    /** 按标签找全部仓库，最近登记的排在最前。 */
    public List<Entry> findAllByLabel(String label) {
        String clean = LabelText.sanitize(label);
        if (clean.isEmpty()) {
            return List.of();
        }
        List<Entry> matches = new ArrayList<>();
        for (Entry entry : entries.values()) {
            if (entry.label().equals(clean)) {
                matches.add(0, entry);
            }
        }
        return matches;
    }

    public List<Entry> all() {
        return List.copyOf(entries.values());
    }

    public int size() {
        return entries.size();
    }

    public void clear() {
        if (!entries.isEmpty()) {
            entries.clear();
            setDirty();
        }
    }

    // ---------------- 序列化 ----------------

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Entry entry : entries.values()) {
            CompoundTag item = new CompoundTag();
            item.putLong("pos", entry.pos().asLong());
            item.putString("label", entry.label());
            item.putInt("slots", entry.slots());
            list.add(item);
        }
        tag.put("warehouses", list);
        return tag;
    }

    static WarehouseDirectory load(CompoundTag tag, HolderLookup.Provider registries) {
        WarehouseDirectory directory = new WarehouseDirectory();
        ListTag list = tag.getList("warehouses", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag item = list.getCompound(i);
            BlockPos pos = BlockPos.of(item.getLong("pos"));
            directory.entries.put(pos, new Entry(pos,
                    LabelText.sanitize(item.getString("label")), item.getInt("slots")));
        }
        return directory;
    }
}
