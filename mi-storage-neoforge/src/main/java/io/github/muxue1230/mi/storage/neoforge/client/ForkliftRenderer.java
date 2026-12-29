package io.github.muxue1230.mi.storage.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.muxue1230.mi.storage.neoforge.forklift.ForkliftEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

/**
 * 叉车渲染器：用占位贴图贴一个长方体（真模型留待美术 pass，但至少世界里看得见）。
 */
public class ForkliftRenderer extends EntityRenderer<ForkliftEntity> {
    private static final ResourceLocation TEX =
            ResourceLocation.fromNamespaceAndPath("mi_storage", "textures/entity/forklift.png");

    public ForkliftRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(ForkliftEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        float halfWidth = Math.max(0.2F, entity.getBbWidth() * 0.5F);
        float height = Math.max(0.2F, entity.getBbHeight());
        PlaceholderBoxRenderer.render(poseStack, buffer, packedLight, TEX, halfWidth, height, halfWidth * 1.4F);
    }

    @Override
    public ResourceLocation getTextureLocation(ForkliftEntity entity) {
        return TEX;
    }
}
