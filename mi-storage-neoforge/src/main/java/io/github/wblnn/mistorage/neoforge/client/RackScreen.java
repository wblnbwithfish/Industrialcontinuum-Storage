package io.github.wblnn.mistorage.neoforge.client;

import io.github.wblnn.mistorage.neoforge.menu.RackMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * 货架界面。
 *
 * <p>形状照 {@link CrateScreen}（同一个 {@link AbstractStorageScreen} 基类）。
 * 翻页按钮与冻结叠层属于 C2-b：本轮先把菜单侧的分页/冻结契约与 gametest 立住，
 * 视觉部分要靠 runClient 人工验收，我不在这里写没法验证的控件代码。</p>
 */
public class RackScreen extends AbstractStorageScreen<RackMenu> {
    public RackScreen(RackMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
    }
}
