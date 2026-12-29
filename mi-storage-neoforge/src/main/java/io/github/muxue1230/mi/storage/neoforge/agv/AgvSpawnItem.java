package io.github.muxue1230.mi.storage.neoforge.agv;

import io.github.muxue1230.mi.storage.neoforge.MiStorageEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

/**
 * AGV 生成物品：右键地面生成一台 AGV（与叉车刷怪蛋同款自建物品）。
 *
 * <p>原版 {@code SpawnEggItem} 只接受 {@code EntityType<? extends Mob>}，AGV 是普通实体；
 * 生成后立刻用 {@link AgvEntity#agv()} 把逻辑坐标定在落点格，避免首次 tick 前停在 (0,0)。</p>
 */
public class AgvSpawnItem extends Item {
    public AgvSpawnItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!(context.getLevel() instanceof ServerLevel level)) {
            return InteractionResult.SUCCESS;
        }
        BlockPos pos = context.getClickedPos().relative(context.getClickedFace());
        AgvEntity agv = new AgvEntity(MiStorageEntities.AGV.get(), level);
        agv.moveTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, context.getRotation() + 180.0F, 0.0F);
        agv.agv(); // 初始化逻辑坐标 = 生成格
        if (!level.addFreshEntity(agv)) {
            return InteractionResult.FAIL;
        }
        if (context.getPlayer() != null && !context.getPlayer().isCreative()) {
            context.getItemInHand().shrink(1);
        }
        return InteractionResult.CONSUME;
    }
}
