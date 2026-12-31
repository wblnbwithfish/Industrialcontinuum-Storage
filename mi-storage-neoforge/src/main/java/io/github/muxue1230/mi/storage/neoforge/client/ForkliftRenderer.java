package io.github.muxue1230.mi.storage.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.muxue1230.mi.storage.neoforge.forklift.ForkliftEntity;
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
 * 托盘叉车 3D 多部件渲染器：随实体朝向旋转（+Z 为车头货叉方向），包含：
 * 四轮 + 底盘 + 工业黄配重车身 + 后部黄黑警示杠 + 驾驶座 + 四柱防滚护顶架 + 警示顶灯 + 双立柱门架 + 双钢货叉。
 */
public class ForkliftRenderer extends EntityRenderer<ForkliftEntity> {
    private static final ResourceLocation TEX =
            ResourceLocation.fromNamespaceAndPath("mi_storage", "textures/entity/forklift.png");

    private final ItemRenderer itemRenderer;

    public ForkliftRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.itemRenderer = context.getItemRenderer();
        this.shadowRadius = 0.65F;
    }

    @Override
    public void render(ForkliftEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();
        // Minecraft yRot=0 面向 +Z，绕 Y 轴旋 -entityYaw 后本地 +Z 与运动方向一致
        poseStack.mulPose(Axis.YP.rotationDegrees(-entityYaw));

        VertexConsumer vc = buffer.getBuffer(RenderType.entityCutoutNoCull(TEX));
        PoseStack.Pose pose = poseStack.last();

        // 1. 四个橡胶车轮（tile 3,0）
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.50F, 0.00F, 0.20F, -0.34F, 0.28F, 0.48F, 3, 0);
        PlaceholderBoxRenderer.part(vc, pose, packedLight,  0.34F, 0.00F, 0.20F,  0.50F, 0.28F, 0.48F, 3, 0);
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.48F, 0.00F, -0.52F, -0.34F, 0.24F, -0.26F, 3, 0);
        PlaceholderBoxRenderer.part(vc, pose, packedLight,  0.34F, 0.00F, -0.52F,  0.48F, 0.24F, -0.26F, 3, 0);

        // 2. 深钢底盘与车轴（tile 3,1）
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.38F, 0.12F, -0.56F, 0.38F, 0.26F, 0.48F, 3, 1);

        // 3. 工业黄主车身与后配重块（tile 0,0）
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.44F, 0.26F, -0.62F, 0.44F, 0.66F, 0.44F, 0, 0);
        // 后配重加高块
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.42F, 0.66F, -0.64F, 0.42F, 0.80F, -0.26F, 0, 0);
        // 后部黄黑警示防撞杠（tile 1,0）
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.45F, 0.24F, -0.68F, 0.45F, 0.44F, -0.62F, 1, 0);

        // 4. 驾驶座与方向盘控制台（tile 2,1）
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.22F, 0.66F, -0.24F, 0.22F, 0.78F, 0.08F, 2, 1);
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.22F, 0.78F, -0.26F, 0.22F, 1.02F, -0.18F, 2, 1);
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.12F, 0.66F, 0.22F, 0.12F, 0.96F, 0.36F, 2, 1);

        // 5. 四柱防滚护顶架 ROPS（tile 0,1）
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.40F, 0.66F, -0.56F, -0.34F, 1.42F, -0.50F, 0, 1);
        PlaceholderBoxRenderer.part(vc, pose, packedLight,  0.34F, 0.66F, -0.56F,  0.40F, 1.42F, -0.50F, 0, 1);
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.40F, 0.66F,  0.32F, -0.34F, 1.42F,  0.38F, 0, 1);
        PlaceholderBoxRenderer.part(vc, pose, packedLight,  0.34F, 0.66F,  0.32F,  0.40F, 1.42F,  0.38F, 0, 1);
        // 顶棚框
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.42F, 1.42F, -0.58F,  0.42F, 1.48F,  0.40F, 0, 1);
        // 顶棚琥珀警示灯（tile 1,1）
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.08F, 1.48F, -0.48F,  0.08F, 1.60F, -0.32F, 1, 1);

        // 6. 前置双立柱固定外门架 + 动态伸缩内门架 + 随门架升降的货叉架/双货叉（tile 2,0）
        float liftY = entity.renderLiftHeight(partialTick);
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.32F, 0.14F, 0.48F, -0.22F, 1.56F, 0.58F, 2, 0);
        PlaceholderBoxRenderer.part(vc, pose, packedLight,  0.22F, 0.14F, 0.48F,  0.32F, 1.56F, 0.58F, 2, 0);
        // 门架横梁
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.32F, 1.46F, 0.48F,  0.32F, 1.56F, 0.58F, 2, 0);
        if (liftY > 0.25F) {
            float innerTop = 1.56F + liftY;
            PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.24F, 0.80F, 0.50F, -0.17F, innerTop, 0.56F, 2, 0);
            PlaceholderBoxRenderer.part(vc, pose, packedLight,  0.17F, 0.80F, 0.50F,  0.24F, innerTop, 0.56F, 2, 0);
            PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.24F, innerTop - 0.08F, 0.50F, 0.24F, innerTop, 0.56F, 2, 0);
        }
        // 可升降货叉架与两根前伸钢质货叉
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.36F, 0.16F + liftY, 0.56F,  0.36F, 0.46F + liftY, 0.62F, 2, 0);
        PlaceholderBoxRenderer.part(vc, pose, packedLight, -0.30F, 0.08F + liftY, 0.60F, -0.18F, 0.14F + liftY, 1.24F, 2, 0);
        PlaceholderBoxRenderer.part(vc, pose, packedLight,  0.18F, 0.08F + liftY, 0.60F,  0.30F, 0.14F + liftY, 1.24F, 2, 0);

        // 7. 货叉上的同步整托与货物堆叠（随货叉同步升降）
        ItemStack cargo = entity.clientCargo();
        if (!cargo.isEmpty()) {
            poseStack.pushPose();
            poseStack.translate(0.0F, 0.28F + liftY, 0.92F);
            poseStack.scale(0.58F, 0.58F, 0.58F);
            itemRenderer.renderStatic(cargo, ItemDisplayContext.FIXED, packedLight, OverlayTexture.NO_OVERLAY,
                    poseStack, buffer, entity.level(), entity.getId());
            poseStack.popPose();

            ItemStack cargoItem = entity.clientCargoItem();
            float fill = entity.clientCargoFill();
            if (!cargoItem.isEmpty() && fill > 0.0F) {
                int layers = fill > 0.66F ? 3 : (fill > 0.33F ? 2 : 1);
                float scale = 0.28F + 0.10F * fill;
                for (int i = 0; i < layers; i++) {
                    poseStack.pushPose();
                    poseStack.translate(0.0F, 0.48F + liftY + i * (scale * 0.42F), 0.92F);
                    if (i % 2 == 1) {
                        poseStack.mulPose(Axis.YP.rotationDegrees(45.0F));
                    }
                    poseStack.scale(scale, scale, scale);
                    itemRenderer.renderStatic(cargoItem, ItemDisplayContext.FIXED, packedLight,
                            OverlayTexture.NO_OVERLAY, poseStack, buffer, entity.level(), entity.getId() + i);
                    poseStack.popPose();
                }
            }
        }

        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(ForkliftEntity entity) {
        return TEX;
    }
}
