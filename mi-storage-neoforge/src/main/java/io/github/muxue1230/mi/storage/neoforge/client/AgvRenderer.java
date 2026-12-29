package io.github.muxue1230.mi.storage.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.muxue1230.mi.storage.neoforge.agv.AgvEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

/**
 * AGV 渲染器：用占位贴图贴一个扁平长方体（真模型留待美术 pass，但至少世界里看得见）。
 */
public class AgvRenderer extends EntityRenderer<AgvEntity> {
    private static final ResourceLocation TEX =
            ResourceLocation.fromNamespaceAndPath("mi_storage", "textures/entity/agv.png");

    public AgvRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(AgvEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        float halfWidth = Math.max(0.2F, entity.getBbWidth() * 0.5F);
        float height = Math.max(0.2F, entity.getBbHeight());
        PlaceholderBoxRenderer.render(poseStack, buffer, packedLight, TEX, halfWidth, height, halfWidth * 1.3F);
    }

    @Override
    public ResourceLocation getTextureLocation(AgvEntity entity) {
        return TEX;
    }
}
