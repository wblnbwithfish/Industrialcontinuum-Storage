package io.github.muxue1230.mi.storage.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import io.github.muxue1230.mi.storage.neoforge.pallet.PalletBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.roller.RollerBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.scan.ScanGateBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.sorter.SorterBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.weigh.WeighScaleBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/**
 * 单元载荷与输送设施世界内渲染器：
 * <ul>
 *   <li>{@link PalletBlockEntity}：在放置的托盘 / 物料笼上方按填充度渲染货物堆叠；</li>
 *   <li>{@link RollerBlockEntity} / {@link SorterBlockEntity}：渲染台面整托单元并沿 {@code facing()} 按 {@code progress} 平滑推进；</li>
 *   <li>{@link WeighScaleBlockEntity} / {@link ScanGateBlockEntity}：在台面渲染停留的整托单元及货物指示。</li>
 * </ul>
 */
public class UnitLoadBlockEntityRenderer<T extends BlockEntity> implements BlockEntityRenderer<T> {
    private final ItemRenderer itemRenderer;

    public UnitLoadBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
        this.itemRenderer = context.getItemRenderer();
    }

    @Override
    public void render(T be, float partialTick, PoseStack poseStack, MultiBufferSource buffer,
                       int packedLight, int packedOverlay) {
        if (be instanceof PalletBlockEntity pallet) {
            boolean isCage = be.getBlockState().is(MiStorageBlocks.CAGE.get());
            float baseY = isCage ? 0.22F : 0.26F;
            renderCargoStack(poseStack, buffer, packedLight, packedOverlay, be,
                    pallet.displayItemId(), pallet.displayFill(), 0.5F, baseY, 0.5F, isCage ? 0.42F : 0.52F);
            return;
        }

        ItemStack unit = null;
        ResourceLocation itemId = null;
        float fill = 0.0F;
        Direction facing = Direction.NORTH;
        double progress = 0.5D;
        float deckY = 0.34F;

        if (be instanceof RollerBlockEntity roller) {
            unit = roller.unit();
            itemId = roller.displayItemId();
            fill = roller.displayFill();
            facing = roller.facing();
            progress = roller.progress();
            deckY = 0.34F;
        } else if (be instanceof SorterBlockEntity sorter) {
            unit = sorter.unit();
            itemId = sorter.displayItemId();
            fill = sorter.displayFill();
            facing = sorter.facing();
            progress = sorter.progress();
            deckY = 0.38F;
        } else if (be instanceof WeighScaleBlockEntity scale) {
            unit = scale.unit();
            itemId = scale.displayItemId();
            fill = scale.displayFill();
            deckY = 0.33F;
        } else if (be instanceof ScanGateBlockEntity gate) {
            unit = gate.unit();
            itemId = gate.displayItemId();
            fill = gate.displayFill();
            deckY = 0.26F;
        }

        if (unit == null || unit.isEmpty()) {
            return;
        }

        float offset = (be instanceof RollerBlockEntity || be instanceof SorterBlockEntity)
                ? (float) ((progress - 0.5D) * 0.5D)
                : 0.0F;
        float x = 0.5F + facing.getStepX() * offset;
        float z = 0.5F + facing.getStepZ() * offset;

        poseStack.pushPose();
        poseStack.translate(x, deckY + 0.14F, z);
        poseStack.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
        poseStack.scale(0.55F, 0.55F, 0.55F);
        itemRenderer.renderStatic(unit, ItemDisplayContext.FIXED, packedLight, packedOverlay,
                poseStack, buffer, be.getLevel(), 0);
        poseStack.popPose();

        renderCargoStack(poseStack, buffer, packedLight, packedOverlay, be,
                itemId, fill, x, deckY + 0.28F, z, 0.34F);
    }

    private void renderCargoStack(PoseStack poseStack, MultiBufferSource buffer, int packedLight, int packedOverlay,
                                  BlockEntity be, @Nullable ResourceLocation itemId, float fill,
                                  float x, float baseY, float z, float baseScale) {
        if (itemId == null || fill <= 0.0F) {
            return;
        }
        Item cargoItem = BuiltInRegistries.ITEM.get(itemId);
        if (cargoItem == Items.AIR) {
            return;
        }
        ItemStack stack = new ItemStack(cargoItem, 1);
        float clampedFill = Math.min(1.0F, Math.max(0.0F, fill));
        int layers = clampedFill > 0.66F ? 3 : (clampedFill > 0.33F ? 2 : 1);
        float scale = baseScale * (0.72F + 0.28F * clampedFill);
        for (int i = 0; i < layers; i++) {
            poseStack.pushPose();
            float layerY = baseY + 0.12F + i * (scale * 0.42F);
            poseStack.translate(x, layerY, z);
            if (i % 2 == 1) {
                poseStack.mulPose(Axis.YP.rotationDegrees(45.0F));
            }
            poseStack.scale(scale, scale, scale);
            itemRenderer.renderStatic(stack, ItemDisplayContext.FIXED, packedLight, packedOverlay,
                    poseStack, buffer, be.getLevel(), i);
            poseStack.popPose();
        }
    }
}
