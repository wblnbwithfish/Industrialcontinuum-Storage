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
    private static final int FOOTER_HEIGHT = 20;
    private static final int TOTAL_COLS = RackMenu.GRID_COLS + 1;
    private static final int INSERT_ACCENT = 0xFF3E8E7E;

    public RackScreen(RackMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
    }

    @Override
    protected void init() {
        super.init();
        // 货架面板包含左侧插入槽 + 9 列只读网格（共 10 列），并在快捷栏下方预留独立翻页底栏，避免按钮遮挡玩家快捷栏
        this.imageWidth = PADDING * 2 + TOTAL_COLS * SLOT_SIZE;
        this.imageHeight += FOOTER_HEIGHT;
        this.inventoryLabelY = SLOT_TOP + visibleRows() * SLOT_SIZE + 4;
        this.leftPos = (this.width - this.imageWidth) / 2;
        this.topPos = (this.height - this.imageHeight) / 2;
        int y = topPos + imageHeight - BUTTON_H - 4;
        addRenderableWidget(Button.builder(Component.literal("<"),
                        b -> sendButton(RackMenu.BUTTON_PREV))
                .bounds(leftPos + PADDING, y, BUTTON_W, BUTTON_H).build());
        addRenderableWidget(Button.builder(Component.literal(">"),
                        b -> sendButton(RackMenu.BUTTON_NEXT))
                .bounds(leftPos + imageWidth - PADDING - BUTTON_W, y, BUTTON_W, BUTTON_H).build());
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        graphics.fill(x, y, x + imageWidth, y + imageHeight, 0xC0101010);
        graphics.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, 0xFF2B2B2B);
        int slotTop = y + SLOT_TOP;
        // 左侧插入槽（x = PADDING, y = SLOT_TOP），带青绿细框提示
        int insX = x + PADDING;
        graphics.fill(insX - 1, slotTop - 1, insX + 17, slotTop + 17, INSERT_ACCENT);
        graphics.fill(insX, slotTop, insX + 16, slotTop + 16, 0xFF3C3C3C);
        // 右侧 9×6 只读占用网格（x = PADDING + SLOT_SIZE）
        int gridX = x + PADDING + SLOT_SIZE;
        int gridBottom = slotTop + RackMenu.GRID_ROWS * SLOT_SIZE;
        graphics.fill(gridX, slotTop, gridX + RackMenu.GRID_COLS * SLOT_SIZE, gridBottom, 0xFF1A1A1A);
        for (int row = 0; row < RackMenu.GRID_ROWS; row++) {
            for (int col = 0; col < RackMenu.GRID_COLS; col++) {
                int sx = gridX + col * SLOT_SIZE;
                int sy = slotTop + row * SLOT_SIZE;
                graphics.fill(sx, sy, sx + 16, sy + 16, 0xFF3C3C3C);
            }
        }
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
