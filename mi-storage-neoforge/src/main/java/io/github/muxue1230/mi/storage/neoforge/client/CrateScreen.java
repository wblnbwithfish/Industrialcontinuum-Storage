package io.github.muxue1230.mi.storage.neoforge.client;

import io.github.muxue1230.mi.storage.neoforge.menu.CrateMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/** 工业箱界面：锁定槽位描金边（锁定状态经方块更新包同步到客户端方块实体）。 */
public class CrateScreen extends AbstractStorageScreen<CrateMenu> {
    private static final int LOCK_COLOR = 0xFFE8B33A;

    public CrateScreen(CrateMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        super.renderBg(graphics, partialTick, mouseX, mouseY);
        int slots = menu.storageSlots();
        for (int i = 0; i < slots; i++) {
            if (!menu.crate().isLocked(i)) {
                continue;
            }
            Slot slot = menu.slots.get(i);
            if (slot.y < 0) {
                continue; // 滚出可见区的槽位不描边
            }
            int x = leftPos + slot.x;
            int y = topPos + slot.y;
            graphics.fill(x, y, x + 16, y + 1, LOCK_COLOR);
            graphics.fill(x, y + 15, x + 16, y + 16, LOCK_COLOR);
            graphics.fill(x, y, x + 1, y + 16, LOCK_COLOR);
            graphics.fill(x + 15, y, x + 16, y + 16, LOCK_COLOR);
        }
    }
}
