package io.github.muxue1230.mi.storage.logic;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * 拆除掉落队列（纯逻辑）：把大量掉落物按每 tick 上限分批取出，避免一次性喷出掉落风暴。
 *
 * <p>FIFO、整堆不拆分；每条掉落记录自己的掉落位置（不同控制器几乎同时被拆也能各归各位）。
 * 支持 NBT 存档恢复，服务器中途重启也不会丢在途掉落。</p>
 */
public final class DropQueue {
    /** 一条待掉落记录：位置 + 物品堆（副本）。 */
    public record Drop(BlockPos pos, ItemStack stack) {}

    private final Deque<Drop> pending = new ArrayDeque<>();

    /** 入队（空堆 / null 忽略；保存副本与不可变坐标）。 */
    public void enqueue(BlockPos pos, ItemStack stack) {
        if (pos == null || stack == null || stack.isEmpty()) {
            return;
        }
        pending.addLast(new Drop(pos.immutable(), stack.copy()));
    }

    public int size() {
        return pending.size();
    }

    public boolean isEmpty() {
        return pending.isEmpty();
    }

    /** 取出至多 {@code maxStacks} 条掉落（整堆，不拆分）；不足则全部取出。 */
    public List<Drop> drain(int maxStacks) {
        if (maxStacks <= 0 || pending.isEmpty()) {
            return List.of();
        }
        List<Drop> out = new ArrayList<>(Math.min(maxStacks, pending.size()));
        for (int i = 0; i < maxStacks && !pending.isEmpty(); i++) {
            out.add(pending.pollFirst());
        }
        return out;
    }

    /** 序列化待掉落队列。 */
    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (Drop drop : pending) {
            CompoundTag entry = new CompoundTag();
            entry.putLong("pos", drop.pos().asLong());
            entry.put("stack", drop.stack().save(registries));
            list.add(entry);
        }
        tag.put("pending", list);
        return tag;
    }

    /** 从存档恢复（先清空当前队列）。 */
    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        pending.clear();
        if (tag == null) {
            return;
        }
        ListTag list = tag.getList("pending", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            ItemStack stack = ItemStack.parseOptional(registries, entry.getCompound("stack"));
            if (!stack.isEmpty()) {
                pending.addLast(new Drop(BlockPos.of(entry.getLong("pos")), stack));
            }
        }
    }
}
