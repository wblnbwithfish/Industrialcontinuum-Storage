package io.github.muxue1230.mi.storage.neoforge.net;

import io.github.muxue1230.mi.storage.neoforge.forklift.ForkliftEntity;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 客户端 → 服务端：骑乘叉车时触发货叉取放（R）或门架高度切换（V）。
 *
 * <p>服务端校验调用玩家必须是该叉车的当前驾驶乘客，防止远程伪造操作。</p>
 */
public record ForkliftActionPayload(int entityId, byte action) implements CustomPacketPayload {
    public static final byte ACTION_FORK = 0;
    public static final byte ACTION_MAST = 1;

    public static final CustomPacketPayload.Type<ForkliftActionPayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("mi_storage", "forklift_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ForkliftActionPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, ForkliftActionPayload::entityId,
                    ByteBufCodecs.BYTE, ForkliftActionPayload::action,
                    ForkliftActionPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(ForkliftActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player().level() instanceof ServerLevel serverLevel)) {
                return;
            }
            if (!(serverLevel.getEntity(payload.entityId()) instanceof ForkliftEntity forklift)) {
                return;
            }
            if (forklift.getControllingPassenger() != context.player()) {
                return;
            }
            if (payload.action() == ACTION_FORK) {
                forklift.performForkAction(serverLevel, context.player());
            } else if (payload.action() == ACTION_MAST) {
                forklift.cycleMastLevel(context.player());
            }
        });
    }
}
