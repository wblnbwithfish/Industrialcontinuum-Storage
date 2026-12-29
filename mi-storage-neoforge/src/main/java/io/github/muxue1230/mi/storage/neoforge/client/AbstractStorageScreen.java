package io.github.muxue1230.mi.storage.neoforge.client;

import io.github.muxue1230.mi.storage.neoforge.menu.AbstractStorageMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * 仓储类 GUI 基类：不依赖贴图，直接画一块底板 + 槽位。
 * 发布前若要美化，只替换这里的 renderBg 即可，子类不用动。
 *
 * <p>仓储区最多显示 {@link AbstractStorageMenu#MAX_VISIBLE_ROWS} 行，超出部分
 * （钢箱 81 槽 = 9 行、不锈钢箱 108 槽 = 12 行）靠右侧滚动条 + 滚轮查看：
 * 滚动时把不可见的容器槽挪到屏幕外（不渲染、不可点），玩家背包槽保持不动。</p>
 */
public abstract class AbstractStorageScreen<T extends AbstractStorageMenu> extends AbstractContainerScreen<T> {
    protected static final int PADDING = 8;
    protected static final int SLOT_SIZE = 18;
    protected static final int SLOT_TOP = 18;
    protected static final int COLS = 9;
    private static final int SCROLLBAR_W = 6;
    private static final int SCROLLBAR_X = PADDING + COLS * SLOT_SIZE + 2;
    private static final int TRACK_COLOR = 0xFF1A1A1A;
    private static final int THUMB_COLOR = 0xFF8A8A8A;
    private static final int THUMB_ACTIVE_COLOR = 0xFFB8B8B8;

    /** 当前滚动到的首行（仅对超过可见行数的容器生效）。 */
    private int scrollRow;
    private boolean draggingScrollbar;

    protected AbstractStorageScreen(T menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.inventoryLabelY = this.imageHeight - 94;
    }

    protected int rows() {
        return (menu.storageSlots() + 8) / 9;
    }

    /** 面板里实际画出来的仓储行数：超过上限就只画上限行，其余靠滚动查看。 */
    protected int visibleRows() {
        return Math.min(rows(), AbstractStorageMenu.MAX_VISIBLE_ROWS);
    }

    protected int maxScrollRow() {
        return Math.max(0, rows() - visibleRows());
    }

    public int scrollRow() {
        return scrollRow;
    }

    @Override
    protected void init() {
        this.imageWidth = PADDING * 2 + COLS * SLOT_SIZE;
        this.imageHeight = SLOT_TOP + visibleRows() * SLOT_SIZE + 14 + 3 * SLOT_SIZE + 4 + 18 + 6;
        this.inventoryLabelY = this.imageHeight - 94;
        super.init();
        this.scrollRow = Math.max(0, Math.min(scrollRow, maxScrollRow()));
        applyScroll();
    }

    /** 按滚动偏移重排容器槽位：可见行落到面板内，其余行挪到屏幕外（不渲染、不可点）。 */
    private void applyScroll() {
        if (maxScrollRow() <= 0) {
            return;
        }
        menu.setStorageSlotLayout(PADDING, SLOT_TOP, scrollRow, visibleRows());
    }

    private void setScrollRow(int row) {
        int clamped = Math.max(0, Math.min(row, maxScrollRow()));
        if (clamped != scrollRow) {
            scrollRow = clamped;
            applyScroll();
        }
    }

    private int trackTop() {
        return topPos + SLOT_TOP;
    }

    private int trackHeight() {
        return visibleRows() * SLOT_SIZE;
    }

    private int thumbHeight() {
        return Math.max(16, trackHeight() * visibleRows() / Math.max(1, rows()));
    }

    private int thumbTop() {
        int max = maxScrollRow();
        if (max <= 0) {
            return trackTop();
        }
        int travel = trackHeight() - thumbHeight();
        return trackTop() + (int) ((long) travel * scrollRow / max);
    }

    private boolean inPanel(double mouseX, double mouseY) {
        return mouseX >= leftPos && mouseX < leftPos + imageWidth
                && mouseY >= topPos && mouseY < topPos + imageHeight;
    }

    private boolean inScrollbar(double mouseX, double mouseY) {
        int x0 = leftPos + SCROLLBAR_X;
        return maxScrollRow() > 0
                && mouseX >= x0 && mouseX < x0 + SCROLLBAR_W
                && mouseY >= trackTop() && mouseY < trackTop() + trackHeight();
    }

    private void scrollToMouse(double mouseY) {
        int travel = trackHeight() - thumbHeight();
        if (travel <= 0 || maxScrollRow() <= 0) {
            setScrollRow(0);
            return;
        }
        double rel = (mouseY - trackTop() - thumbHeight() / 2.0) / travel;
        setScrollRow((int) Math.round(rel * maxScrollRow()));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (maxScrollRow() > 0 && scrollY != 0.0 && inPanel(mouseX, mouseY)) {
            setScrollRow(scrollRow - (int) Math.signum(scrollY));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && inScrollbar(mouseX, mouseY)) {
            draggingScrollbar = true;
            scrollToMouse(mouseY);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingScrollbar && button == 0) {
            scrollToMouse(mouseY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && draggingScrollbar) {
            draggingScrollbar = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }

    @Override
    protected void renderSlot(GuiGraphics graphics, Slot slot) {
        if (slot.y == AbstractStorageMenu.HIDDEN_SLOT_Y) {
            return;
        }
        super.renderSlot(graphics, slot);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        graphics.fill(x, y, x + imageWidth, y + imageHeight, 0xC0101010);
        graphics.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, 0xFF2B2B2B);
        int slotTop = y + SLOT_TOP;
        int slotBottom = slotTop + visibleRows() * SLOT_SIZE;
        graphics.fill(x + PADDING, slotTop, x + PADDING + COLS * SLOT_SIZE, slotBottom, 0xFF1A1A1A);
        for (int row = 0; row < visibleRows(); row++) {
            for (int col = 0; col < COLS; col++) {
                int sx = x + PADDING + col * SLOT_SIZE;
                int sy = slotTop + row * SLOT_SIZE;
                graphics.fill(sx, sy, sx + 16, sy + 16, 0xFF3C3C3C);
            }
        }
        if (maxScrollRow() > 0) {
            int barX = x + SCROLLBAR_X;
            graphics.fill(barX, slotTop, barX + SCROLLBAR_W, slotBottom, TRACK_COLOR);
            int thumbY = thumbTop();
            graphics.fill(barX, thumbY, barX + SCROLLBAR_W, thumbY + thumbHeight(),
                    draggingScrollbar ? THUMB_ACTIVE_COLOR : THUMB_COLOR);
        }
    }
}
