package io.github.muxue1230.mi.storage.neoforge.drop;

import io.github.muxue1230.mi.storage.logic.DropQueue;
import io.github.muxue1230.mi.storage.neoforge.MiStorageConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.List;

/**
 * 每维度一份的分 tick 拆除掉落队列（G1：拆除掉落风暴分 tick 不卡）。
 *
 * <p>控制器被拆时把全部托盘/内容 {@link #enqueue} 进来，由
 * {@code LevelTickEvent.Post} 每 tick 调 {@link #flush} 最多生成
 * {@code drops.stacksPerTick} 堆；队列随存档持久化，重启不丢在途掉落。</p>
 */
public final class QueuedDrops extends SavedData {
    public static final String DATA_NAME = "mi_storage_drops";
    private static final String TAG_QUEUE = "queue";

    private final DropQueue queue = new DropQueue();

    public static QueuedDrops get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(QueuedDrops::new, QueuedDrops::load,
                        net.minecraft.util.datafix.DataFixTypes.LEVEL),
                DATA_NAME);
    }

    public void enqueue(BlockPos pos, ItemStack stack) {
        queue.enqueue(pos, stack);
        setDirty();
    }

    /** 服务端入队分 tick 掉落；非服务端（或测试直接传普通 Level）退回即时掉落。 */
    public static void drop(Level level, BlockPos pos, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        if (level instanceof ServerLevel serverLevel) {
            get(serverLevel).enqueue(pos, stack.copy());
        } else {
            Block.popResource(level, pos, stack);
        }
    }

    public int pending() {
        return queue.size();
    }

    /** 每 tick 最多弹出 stacksPerTick 堆并生成掉落实体；返回本 tick 生成数量。 */
    public int flush(ServerLevel level) {
        int perTick = Math.max(1, MiStorageConfig.dropsStacksPerTick());
        List<DropQueue.Drop> drops = queue.drain(perTick);
        if (drops.isEmpty()) {
            return 0;
        }
        for (DropQueue.Drop drop : drops) {
            Block.popResource(level, drop.pos(), drop.stack());
        }
        setDirty();
        return drops.size();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put(TAG_QUEUE, queue.save(registries));
        return tag;
    }

    private static QueuedDrops load(CompoundTag tag, HolderLookup.Provider registries) {
        QueuedDrops data = new QueuedDrops();
        if (tag.contains(TAG_QUEUE)) {
            data.queue.load(tag.getCompound(TAG_QUEUE), registries);
        }
        return data;
    }
}
