package io.github.muxue1230.mi.storage.neoforge.net;

import io.github.muxue1230.mi.storage.neoforge.zone.HazardClassHandler;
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
 * 客户端 → 服务端：设置危险品库的分类标记。
 *
 * <p>服务端用 {@link HazardClassHandler#apply} 校验后再改状态；非法值被丢弃，
 * 旧分类保持不变，并在动作栏提示玩家。</p>
 */
public record SetHazardClassPayload(BlockPos pos, String hazardClass) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SetHazardClassPayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("mi_storage", "set_hazard_class"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SetHazardClassPayload> STREAM_CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC, SetHazardClassPayload::pos,
                    ByteBufCodecs.STRING_UTF8, SetHazardClassPayload::hazardClass,
                    SetHazardClassPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** 服务端处理：切回主线程再动方块状态；校验玩家到控制器的距离（防远程改分类）。 */
    public static void handleServer(SetHazardClassPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player().level() instanceof ServerLevel serverLevel) {
                if (context.player().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(payload.pos())) > 64.0) {
                    return;
                }
                if (!HazardClassHandler.apply(serverLevel, payload.pos(), payload.hazardClass())) {
                    context.player().displayClientMessage(
                            Component.translatable("message.mi_storage.setting_rejected"), true);
                }
            }
        });
    }
}
