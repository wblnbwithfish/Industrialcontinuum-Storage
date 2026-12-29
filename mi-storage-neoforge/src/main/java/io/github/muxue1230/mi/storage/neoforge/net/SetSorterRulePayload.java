package io.github.muxue1230.mi.storage.neoforge.net;

import io.github.muxue1230.mi.storage.neoforge.sorter.SorterRuleHandler;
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
 * 客户端 → 服务端：设置分拣器某个输出面的规则。
 *
 * <p>服务端用 {@link SorterRuleHandler#apply} 校验后再改状态；非法规则被丢弃，
 * 旧规则保持不变（客户端那边只是显示，不承担校验责任），并在动作栏提示玩家。</p>
 */
public record SetSorterRulePayload(BlockPos pos, int face, String rule) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SetSorterRulePayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("mi_storage", "set_sorter_rule"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SetSorterRulePayload> STREAM_CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC, SetSorterRulePayload::pos,
                    ByteBufCodecs.VAR_INT, SetSorterRulePayload::face,
                    ByteBufCodecs.STRING_UTF8, SetSorterRulePayload::rule,
                    SetSorterRulePayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** 服务端处理：切回主线程再动方块状态；校验玩家到分拣器的距离（防远程改规则）。 */
    public static void handleServer(SetSorterRulePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player().level() instanceof ServerLevel serverLevel) {
                if (context.player().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(payload.pos())) > 64.0) {
                    return;
                }
                if (!SorterRuleHandler.apply(serverLevel, payload.pos(), payload.face(), payload.rule())) {
                    context.player().displayClientMessage(
                            Component.translatable("message.mi_storage.setting_rejected"), true);
                }
            }
        });
    }
}
