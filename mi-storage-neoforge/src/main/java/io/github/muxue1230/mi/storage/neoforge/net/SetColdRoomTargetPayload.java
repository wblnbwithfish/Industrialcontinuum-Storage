package io.github.muxue1230.mi.storage.neoforge.net;

import io.github.muxue1230.mi.storage.neoforge.zone.ColdRoomTargetHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 客户端 → 服务端：设置冷库目标温度（°C）。
 *
 * <p>服务端用 {@link ColdRoomTargetHandler#apply} 校验后再改状态；非法值被丢弃，
 * 旧目标保持不变，并在动作栏提示玩家。</p>
 */
public record SetColdRoomTargetPayload(BlockPos pos, double targetC) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SetColdRoomTargetPayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("mi_storage", "set_cold_room_target"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SetColdRoomTargetPayload> STREAM_CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC, SetColdRoomTargetPayload::pos,
                    ByteBufCodecs.DOUBLE, SetColdRoomTargetPayload::targetC,
                    SetColdRoomTargetPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** 服务端处理：切回主线程再动方块状态；校验玩家到控制器的距离（防远程改目标）。 */
    public static void handleServer(SetColdRoomTargetPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player().level() instanceof ServerLevel serverLevel) {
                if (context.player().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(payload.pos())) > 64.0) {
                    return;
                }
                if (!ColdRoomTargetHandler.apply(serverLevel, payload.pos(), payload.targetC())) {
                    context.player().displayClientMessage(
                            Component.translatable("message.mi_storage.setting_rejected"), true);
                }
            }
        });
    }
}
