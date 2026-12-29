package io.github.muxue1230.mi.storage.neoforge.client;

import io.github.muxue1230.mi.storage.neoforge.menu.ScanGateMenu;
import io.github.muxue1230.mi.storage.neoforge.net.SetScanFilterPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 扫描门过滤界面：一个 EditBox + 一个 apply 按钮。
 *
 * <p>输入格式：{@code label:<子串>} / {@code item:<namespace:id>} / 空 = 清空过滤。
 * 客户端不做校验，直接发 {@link SetScanFilterPayload}；服务端校验后决定是否生效。</p>
 */
public class ScanGateScreen extends AbstractContainerScreen<ScanGateMenu> {
    private EditBox box;

    public ScanGateScreen(ScanGateMenu menu, Inventory playerInventory, Component title) {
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
                Component.translatable("gui.mi_storage.scan_gate.filter"));
        box.setMaxLength(128);
        box.setValue(menu.filter());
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

    private void send() {
        String filter = box == null ? "" : box.getValue();
        PacketDistributor.sendToServer(new SetScanFilterPayload(menu.pos(), filter));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawString(font, Component.translatable("gui.mi_storage.scan_gate.filter"),
                leftPos + 8, topPos + 10, 0xFFCCCCCC, false);
        renderTooltip(graphics, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xC0101010);
        graphics.fill(leftPos + 1, topPos + 1, leftPos + imageWidth - 1, topPos + imageHeight - 1, 0xFF2B2B2B);
    }
}
