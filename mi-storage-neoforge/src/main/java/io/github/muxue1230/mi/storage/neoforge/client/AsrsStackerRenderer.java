package io.github.muxue1230.mi.storage.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.muxue1230.mi.storage.neoforge.asrs.AsrsBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

/**
 * 立体仓库堆垛机指示渲染器（{@link AsrsBlockEntity}）：
 * 在控制器表面渲染由 {@code displayStep}/{@code displayQueue} 驱动的动态堆垛车游标、
 * 库位填充条（{@code displayFill}）及磨损/队列状态 LED 条。
 */
public class AsrsStackerRenderer implements BlockEntityRenderer<AsrsBlockEntity> {
    public AsrsStackerRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(AsrsBlockEntity be, float partialTick, PoseStack poseStack, MultiBufferSource buffer,
                       int packedLight, int packedOverlay) {
        float fill = Math.min(1.0F, Math.max(0.0F, be.displayFill()));
        int queue = be.displayQueue();
        boolean worn = be.displayWorn();
        long step = be.displayStep();

        double phase = step * 0.45D;
        if (queue > 0 && be.getLevel() != null) {
            phase += (be.getLevel().getGameTime() + partialTick) * 0.18D;
        }
        float carriageY = 0.22F + 0.52F * (float) (0.5D + 0.5D * Math.sin(phase));
        int statusColor = worn ? 0xFFEF4444 : (queue > 0 ? 0xFFF59E0B : 0xFF22C55E);
        int fillColor = 0xFF38BDF8;

        VertexConsumer vc = buffer.getBuffer(RenderType.gui());
        PoseStack.Pose pose = poseStack.last();

        float fillTop = fill > 0.0F ? 0.18F + Math.max(0.03F, 0.58F * fill) : 0.18F;

        // 北(-Z) / 南(+Z) / 西(-X) / 东(+X)：左侧为库存填充柱，右侧为动态堆垛机导轨与滑块，顶部为状态 LED
        renderFaceNorth(vc, pose, fill, fillTop, fillColor, carriageY, statusColor);
        renderFaceSouth(vc, pose, fill, fillTop, fillColor, carriageY, statusColor);
        renderFaceWest(vc, pose, fill, fillTop, fillColor, carriageY, statusColor);
        renderFaceEast(vc, pose, fill, fillTop, fillColor, carriageY, statusColor);
    }

    private static void renderFaceNorth(VertexConsumer vc, PoseStack.Pose pose,
                                        float fill, float fillTop, int fillColor,
                                        float carriageY, int statusColor) {
        float zBg = -0.003F;
        float zFg = -0.005F;
        TankGaugeRenderer.quadNorth(vc, pose, 0.20F, 0.16F, 0.36F, 0.78F, zBg, 0xFF14181F);
        if (fill > 0.0F) {
            TankGaugeRenderer.quadNorth(vc, pose, 0.22F, 0.18F, 0.34F, fillTop, zFg, fillColor);
        }
        TankGaugeRenderer.quadNorth(vc, pose, 0.58F, 0.16F, 0.76F, 0.78F, zBg, 0xFF1E242E);
        TankGaugeRenderer.quadNorth(vc, pose, 0.65F, 0.18F, 0.69F, 0.76F, zFg, 0xFF475569);
        TankGaugeRenderer.quadNorth(vc, pose, 0.59F, carriageY, 0.75F, carriageY + 0.07F, -0.007F, 0xFFFACC15);
        TankGaugeRenderer.quadNorth(vc, pose, 0.20F, 0.84F, 0.80F, 0.91F, zFg, statusColor);
    }

    private static void renderFaceSouth(VertexConsumer vc, PoseStack.Pose pose,
                                        float fill, float fillTop, int fillColor,
                                        float carriageY, int statusColor) {
        float zBg = 1.003F;
        float zFg = 1.005F;
        TankGaugeRenderer.quadSouth(vc, pose, 0.20F, 0.16F, 0.36F, 0.78F, zBg, 0xFF14181F);
        if (fill > 0.0F) {
            TankGaugeRenderer.quadSouth(vc, pose, 0.22F, 0.18F, 0.34F, fillTop, zFg, fillColor);
        }
        TankGaugeRenderer.quadSouth(vc, pose, 0.58F, 0.16F, 0.76F, 0.78F, zBg, 0xFF1E242E);
        TankGaugeRenderer.quadSouth(vc, pose, 0.65F, 0.18F, 0.69F, 0.76F, zFg, 0xFF475569);
        TankGaugeRenderer.quadSouth(vc, pose, 0.59F, carriageY, 0.75F, carriageY + 0.07F, 1.007F, 0xFFFACC15);
        TankGaugeRenderer.quadSouth(vc, pose, 0.20F, 0.84F, 0.80F, 0.91F, zFg, statusColor);
    }

    private static void renderFaceWest(VertexConsumer vc, PoseStack.Pose pose,
                                       float fill, float fillTop, int fillColor,
                                       float carriageY, int statusColor) {
        float xBg = -0.003F;
        float xFg = -0.005F;
        TankGaugeRenderer.quadWest(vc, pose, xBg, 0.16F, 0.20F, 0.78F, 0.36F, 0xFF14181F);
        if (fill > 0.0F) {
            TankGaugeRenderer.quadWest(vc, pose, xFg, 0.18F, 0.22F, fillTop, 0.34F, fillColor);
        }
        TankGaugeRenderer.quadWest(vc, pose, xBg, 0.16F, 0.58F, 0.78F, 0.76F, 0xFF1E242E);
        TankGaugeRenderer.quadWest(vc, pose, xFg, 0.18F, 0.65F, 0.76F, 0.69F, 0xFF475569);
        TankGaugeRenderer.quadWest(vc, pose, -0.007F, carriageY, 0.59F, carriageY + 0.07F, 0.75F, 0xFFFACC15);
        TankGaugeRenderer.quadWest(vc, pose, xFg, 0.84F, 0.20F, 0.91F, 0.80F, statusColor);
    }

    private static void renderFaceEast(VertexConsumer vc, PoseStack.Pose pose,
                                       float fill, float fillTop, int fillColor,
                                       float carriageY, int statusColor) {
        float xBg = 1.003F;
        float xFg = 1.005F;
        TankGaugeRenderer.quadEast(vc, pose, xBg, 0.16F, 0.20F, 0.78F, 0.36F, 0xFF14181F);
        if (fill > 0.0F) {
            TankGaugeRenderer.quadEast(vc, pose, xFg, 0.18F, 0.22F, fillTop, 0.34F, fillColor);
        }
        TankGaugeRenderer.quadEast(vc, pose, xBg, 0.16F, 0.58F, 0.78F, 0.76F, 0xFF1E242E);
        TankGaugeRenderer.quadEast(vc, pose, xFg, 0.18F, 0.65F, 0.76F, 0.69F, 0xFF475569);
        TankGaugeRenderer.quadEast(vc, pose, 1.007F, carriageY, 0.59F, carriageY + 0.07F, 0.75F, 0xFFFACC15);
        TankGaugeRenderer.quadEast(vc, pose, xFg, 0.84F, 0.20F, 0.91F, 0.80F, statusColor);
    }
}
