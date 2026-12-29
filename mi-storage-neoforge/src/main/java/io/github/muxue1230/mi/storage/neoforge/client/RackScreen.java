package io.github.muxue1230.mi.storage.neoforge.client;

import io.github.muxue1230.mi.storage.neoforge.menu.RackMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * 货架界面：翻页按钮 + 汇总行 + 冻结叠层。
 *
 * <p>底板由 {@link AbstractStorageScreen#renderBg} 用 {@code graphics.fill} 直接画，
 * **不读任何贴图** —— 所以没有「GUI 底图 PNG」可生成，那张资源即使做出来也是死文件。
 * 面板高度由基类按 {@code menu.storageSlots()} 算，{@code RackMenu} 把容器容量报成
 * 54 槽（6 行）来撑够高度，溢出问题在菜单侧就解决了。</p>
 *
 * <p>翻页走 {@code handleInventoryButtonClick → RackMenu.clickMenuButton}：
 * 客户端只发按钮 id，状态在服务端改。</p>
 */
public class RackScreen extends AbstractStorageScreen<RackMenu> {
    private static final int BUTTON_W = 18;
    private static final int BUTTON_H = 14;

    public RackScreen(RackMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
    }

    @Override
    protected void init() {
        super.init();
        int y = topPos + imageHeight - BUTTON_H - 4;
        addRenderableWidget(Button.builder(Component.literal("<"),
                        b -> sendButton(RackMenu.BUTTON_PREV))
                .bounds(leftPos + PADDING, y, BUTTON_W, BUTTON_H).build());
        addRenderableWidget(Button.builder(Component.literal(">"),
                        b -> sendButton(RackMenu.BUTTON_NEXT))
                .bounds(leftPos + imageWidth - PADDING - BUTTON_W, y, BUTTON_W, BUTTON_H).build());
    }

    private void sendButton(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);

        // 汇总行：occupied / free / page / pageCount
        int occupied = menu.dataOccupied();
        int free = menu.dataFree();
        int page = menu.dataPage() + 1;
        int pages = Math.max(1, menu.dataPageCount());
        Component summary = Component.translatable("gui.mi_storage.rack.summary",
                occupied, free, page, pages);
        graphics.drawString(font, summary,
                leftPos + PADDING + BUTTON_W + 4,
                topPos + imageHeight - BUTTON_H + 1, 0xFFCCCCCC, false);

        if (menu.isFrozen()) {
            // 冻结叠层：红色半透明 + 一行提示
            graphics.fill(leftPos + 1, topPos + 1, leftPos + imageWidth - 1, topPos + imageHeight - 1,
                    0x60A00000);
            Component hint = Component.translatable("gui.mi_storage.rack.frozen");
            graphics.drawCenteredString(font, hint,
                    leftPos + imageWidth / 2, topPos + imageHeight / 2, 0xFFFF6666);
        }
    }
}
