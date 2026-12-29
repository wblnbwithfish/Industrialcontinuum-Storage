package io.github.muxue1230.mi.storage.neoforge.forklift;

import io.github.muxue1230.mi.storage.neoforge.MiStorageEntities;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

/**
 * 叉车生成物品。
 *
 * <p>原版 {@code SpawnEggItem} 只接受 {@code EntityType<? extends Mob>}，而叉车是
 * 普通 {@code Entity}（载货 + 骑乘，不需要 AI），所以自建一个：右键地面生成一台。</p>
 */
public class ForkliftSpawnItem extends Item {
    public ForkliftSpawnItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!(context.getLevel() instanceof ServerLevel level)) {
            return InteractionResult.SUCCESS;
        }
        var pos = context.getClickedPos().relative(context.getClickedFace());
        ForkliftEntity forklift = new ForkliftEntity(MiStorageEntities.FORKLIFT.get(), level);
        forklift.moveTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, context.getRotation() + 180.0F, 0.0F);
        if (!level.addFreshEntity(forklift)) {
            return InteractionResult.FAIL;
        }
        if (context.getPlayer() != null && !context.getPlayer().isCreative()) {
            context.getItemInHand().shrink(1);
        }
        return InteractionResult.CONSUME;
    }
}