package io.github.muxue1230.mi.storage.neoforge.client;

import io.github.muxue1230.mi.storage.neoforge.menu.ColdRoomMenu;
import io.github.muxue1230.mi.storage.neoforge.net.SetColdRoomTargetPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 冷库目标温度界面：一个 EditBox（°C）+ 一个 apply 按钮。
 *
 * <p>客户端只做数字解析，范围/有限性由服务端 {@code ColdRoomTargetHandler} 校验。</p>
 */
public class ColdRoomScreen extends AbstractContainerScreen<ColdRoomMenu> {
    private EditBox box;

    public ColdRoomScreen(ColdRoomMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = 176;
        this.imageHeight = 166;
        this.inventoryLabelY = this.imageHeight - 94;
    }

    @Override
    protected void init() {
        super.init();
        int y = topPos + 22;
        box = new EditBox(font, leftPos + 8, y, 110, 16,
                Component.translatable("gui.mi_storage.cold_room.target"));
        box.setMaxLength(8);
        box.setValue(format(menu.targetCelsius()));
        addRenderableWidget(box);
        setInitialFocus(box);
        addRenderableWidget(Button.builder(Component.translatable("gui.mi_storage.apply"), b -> send())
                .bounds(leftPos + 124, y, 44, 16).build());
    }

    /** 回车等同点 apply；其它键交回父类（输入框聚焦时 E 不会误关界面）。 */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) {
            send();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private static String format(double celsius) {
        return Math.abs(celsius - Math.rint(celsius)) < 1e-9
                ? String.valueOf((int) Math.rint(celsius))
                : String.valueOf(celsius);
    }

    private void send() {
        double target = Double.NaN;
        if (box != null) {
            try {
                target = Double.parseDouble(box.getValue().trim());
            } catch (NumberFormatException ignored) {
                // 解析失败发 NaN，服务端会拒绝并保留旧目标
            }
        }
        PacketDistributor.sendToServer(new SetColdRoomTargetPayload(menu.pos(), target));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawString(font, Component.translatable("gui.mi_storage.cold_room.target"),
                leftPos + 8, topPos + 10, 0xFFCCCCCC, false);
        renderTooltip(graphics, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xC0101010);
        graphics.fill(leftPos + 1, topPos + 1, leftPos + imageWidth - 1, topPos + imageHeight - 1, 0xFF2B2B2B);
    }
}
