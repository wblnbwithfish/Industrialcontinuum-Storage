package io.github.muxue1230.mi.storage.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.AABB;

/**
 * 拆除掉落断言用的近邻探针：只统计水平方向落在方块自身格 1 格内的掉落物，
 * 避免 GameTest 并行/相邻用例的掉落物互相串区。
 */
final class DropProbe {
    private DropProbe() {}

    private static AABB box(BlockPos abs) {
        double cx = abs.getX() + 0.5;
        double cy = abs.getY() + 0.5;
        double cz = abs.getZ() + 0.5;
        return new AABB(cx - 1.0, cy - 2.0, cz - 1.0, cx + 1.0, cy + 3.0, cz + 1.0);
    }

    private static boolean near(ItemEntity entity, BlockPos abs) {
        return Math.abs(entity.getX() - (abs.getX() + 0.5)) < 1.0
                && Math.abs(entity.getZ() - (abs.getZ() + 0.5)) < 1.0;
    }

    /** 统计指定方块格附近掉落的某种物品总量（不删除实体）。 */
    static long count(ServerLevel level, BlockPos abs, Item item) {
        long total = 0L;
        for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class, box(abs))) {
            if (entity.getItem().is(item) && near(entity, abs)) {
                total += entity.getItem().getCount();
            }
        }
        return total;
    }

    /** 统计并移除指定方块格附近掉落的某种物品（清理用）。 */
    static long take(ServerLevel level, BlockPos abs, Item item) {
        long total = 0L;
        for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class, box(abs))) {
            if (entity.getItem().is(item) && near(entity, abs)) {
                total += entity.getItem().getCount();
                entity.discard();
            }
        }
        return total;
    }
}
