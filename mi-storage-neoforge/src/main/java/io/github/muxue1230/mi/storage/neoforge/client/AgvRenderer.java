package io.github.muxue1230.mi.storage.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.muxue1230.mi.storage.neoforge.agv.AgvEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * AGV 3D 多部件渲染器：低矮青白自动导引车（四驱动轮 + 暗钢底盘 + 冰白青色车壳 +
 * 前后黄黑安全防撞条 + 激光雷达传感器 + 顶部十字光学举升载货平台 + 青绿运行状态灯）。
 */
public class AgvRenderer extends EntityRenderer<AgvEntity> {
    private static final ResourceLocation TEX =
            ResourceLocation.fromNamespaceAndPath("mi_storage", "textures/entity/agv.png");

    private final ItemRenderer itemRenderer;

    public AgvRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.itemRenderer = context.getItemRenderer();
        this.shadowRadius = 0.45F;
    }

    @Override
    public void render(AgvEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(-entityYaw));

        VertexConsumer vc = buffer.getBuffer(RenderType.entityCutoutNoCull(TEX));
        PoseStack.Pose pose = poseStack.last();

        // 1. 四个角落驱动轮（tile 3,0）
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.40F, 0.00F,  0.22F, -0.28F, 0.16F,  0.40F, 3, 0);
        PlaceholderBoxRenderer.part(vc, pose, packedLight,  0.28F, 0.00F,  0.22F,  0.40F, 0.16F,  0.40F, 3, 0);
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.40F, 0.00F, -0.40F, -0.28F, 0.16F, -0.22F, 3, 0);
        PlaceholderBoxRenderer.part(vc, pose, packedLight,  0.28F, 0.00F, -0.40F,  0.40F, 0.16F, -0.22F, 3, 0);

        // 2. 深炭底盘（tile 0,1）
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.34F, 0.06F, -0.44F, 0.34F, 0.16F, 0.44F, 0, 1);

        // 3. 洁净冰白青色主车壳（tile 0,0）
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.42F, 0.16F, -0.50F, 0.42F, 0.38F, 0.50F, 0, 0);

        // 4. 前后黄黑安全防撞条（tile 1,0）
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.43F, 0.12F,  0.48F, 0.43F, 0.22F,  0.54F, 1, 0);
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.43F, 0.12F, -0.54F, 0.43F, 0.22F, -0.48F, 1, 0);

        // 5. 前置激光雷达传感器（tile 2,1）
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.18F, 0.22F, 0.50F, 0.18F, 0.34F, 0.55F, 2, 1);

        // 6. 顶部举升载货平台（tile 2,0）
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.34F, 0.38F, -0.38F, 0.34F, 0.46F, 0.38F, 2, 0);

        // 7. 四角青绿状态指示灯（tile 1,1）
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.41F, 0.38F,  0.42F, -0.33F, 0.44F,  0.49F, 1, 1);
        PlaceholderBoxRenderer.part(vc, pose, packedLight,  0.33F, 0.38F,  0.42F,  0.41F, 0.44F,  0.49F, 1, 1);
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.41F, 0.38F, -0.49F, -0.33F, 0.44F, -0.42F, 1, 1);
        PlaceholderBoxRenderer.part(vc, pose, packedLight,  0.33F, 0.38F, -0.49F,  0.41F, 0.44F, -0.42F, 1, 1);

        // 8. 顶部举升载货平台上的同步载货
        ItemStack cargo = entity.clientCargo();
        if (!cargo.isEmpty()) {
            poseStack.pushPose();
            poseStack.translate(0.0F, 0.62F, 0.0F);
            poseStack.scale(0.48F, 0.48F, 0.48F);
            itemRenderer.renderStatic(cargo, ItemDisplayContext.FIXED, packedLight, OverlayTexture.NO_OVERLAY,
                    poseStack, buffer, entity.level(), entity.getId());
            poseStack.popPose();
        }

        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(AgvEntity entity) {
        return TEX;
    }
}
