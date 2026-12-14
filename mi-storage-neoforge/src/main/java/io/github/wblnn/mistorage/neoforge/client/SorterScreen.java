package io.github.wblnn.mistorage.neoforge.client;

import io.github.wblnn.mistorage.neoforge.menu.SorterMenu;
import io.github.wblnn.mistorage.neoforge.net.SetSorterRulePayload;
import io.github.wblnn.mistorage.neoforge.sorter.SorterBlockEntity;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 分拣器规则界面：三个输出面各一个 EditBox + 一个 apply 按钮。
 *
 * <p>输入格式：{@code label:<子串>} / {@code item:<namespace:id>} / 空 = 走默认。
 * 客户端不做校验，直接发 {@link SetSorterRulePayload}；服务端校验后决定是否生效。</p>
 *
 * <p><b>未经验证</b>：EditBox 的渲染与输入需要人眼在客户端确认（记发布门人工验收）。
 * 服务端那一半（校验 + 路由 + 存档）由 gametest 覆盖。</p>
 */
public class SorterScreen extends AbstractContainerScreen<SorterMenu> {
    private static final String[] FACE_LABELS = {"straight", "left", "right"};

    private final EditBox[] boxes = new EditBox[3];

    public SorterScreen(SorterMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = 176;
        this.imageHeight = 166;
        this.inventoryLabelY = this.imageHeight - 94;
    }

    @Override
    protected void init() {
        super.init();
        for (int face = 0; face < 3; face++) {
            int y = topPos + 18 + face * 20;
            EditBox box = new EditBox(font, leftPos + 8, y, 110, 16,
                    Component.literal("rule " + FACE_LABELS[face]));
            box.setMaxLength(128);
            box.setValue(menu.rule(face));
            boxes[face] = box;
            addRenderableWidget(box);
        }
        addRenderableWidget(Button.builder(Component.literal("apply"), b -> sendAll())
                .bounds(leftPos + 124, topPos + 18, 44, 56).build());
    }

    private void sendAll() {
        for (int face = 0; face < 3; face++) {
            String rule = boxes[face] == null ? "" : boxes[face].getValue();
            PacketDistributor.sendToServer(new SetSorterRulePayload(menu.pos(), face, rule));
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        for (int face = 0; face < 3; face++) {
            graphics.drawString(font, FACE_LABELS[face],
                    leftPos + 8, topPos + 8 + face * 20, 0xFFCCCCCC, false);
        }
        renderTooltip(graphics, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xC0101010);
        graphics.fill(leftPos + 1, topPos + 1, leftPos + imageWidth - 1, topPos + imageHeight - 1, 0xFF2B2B2B);
    }

    /** 供测试/调试引用的常量：面索引与 SorterBlockEntity 保持一致。 */
    public static int faceCount() {
        return SorterBlockEntity.FACE_RIGHT + 1;
    }
}
