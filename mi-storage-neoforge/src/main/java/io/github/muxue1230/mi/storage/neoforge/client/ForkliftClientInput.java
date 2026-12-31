package io.github.muxue1230.mi.storage.neoforge.client;

import io.github.muxue1230.mi.storage.neoforge.forklift.ForkliftEntity;
import io.github.muxue1230.mi.storage.neoforge.net.ForkliftActionPayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * 叉车客户端驾驶与按键输入（仅客户端加载）。
 *
 * <ul>
 *   <li>WASD：直接采集 {@code LocalPlayer.input} 喂给 {@link ForkliftEntity#setDrivingInput}；</li>
 *   <li>{@code R}：骑乘态货叉取放（发送 {@link ForkliftActionPayload#ACTION_FORK}）；</li>
 *   <li>{@code V}：骑乘态门架升降档位循环（发送 {@link ForkliftActionPayload#ACTION_MAST}）。</li>
 * </ul>
 */
public final class ForkliftClientInput {
    public static final KeyMapping FORK_ACTION_KEY = new KeyMapping(
            "key.mi_storage.forklift_fork", GLFW.GLFW_KEY_R, "key.categories.mi_storage");
    public static final KeyMapping MAST_CYCLE_KEY = new KeyMapping(
            "key.mi_storage.forklift_mast", GLFW.GLFW_KEY_V, "key.categories.mi_storage");

    private ForkliftClientInput() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(RegisterKeyMappingsEvent.class, ForkliftClientInput::onRegisterKeys);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Pre.class, ForkliftClientInput::onClientTick);
    }

    private static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        event.register(FORK_ACTION_KEY);
        event.register(MAST_CYCLE_KEY);
    }

    private static void onClientTick(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player != null && player.getVehicle() instanceof ForkliftEntity forklift) {
            if (mc.screen != null) {
                forklift.setDrivingInput(0.0F, 0.0F);
                consumeAll();
                return;
            }
            float throttle = (player.input.up ? 1.0F : 0.0F) - (player.input.down ? 1.0F : 0.0F);
            float steer = (player.input.left ? 1.0F : 0.0F) - (player.input.right ? 1.0F : 0.0F);
            forklift.setDrivingInput(throttle, steer);

            while (FORK_ACTION_KEY.consumeClick()) {
                PacketDistributor.sendToServer(
                        new ForkliftActionPayload(forklift.getId(), ForkliftActionPayload.ACTION_FORK));
            }
            while (MAST_CYCLE_KEY.consumeClick()) {
                PacketDistributor.sendToServer(
                        new ForkliftActionPayload(forklift.getId(), ForkliftActionPayload.ACTION_MAST));
            }
        } else {
            consumeAll();
        }
    }

    private static void consumeAll() {
        while (FORK_ACTION_KEY.consumeClick()) {
            // discard clicks when not riding a forklift
        }
        while (MAST_CYCLE_KEY.consumeClick()) {
            // discard clicks when not riding a forklift
        }
    }
}
