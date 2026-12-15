package io.github.wblnn.mistorage.neoforge.client;

import io.github.wblnn.mistorage.neoforge.forklift.ForkliftEntity;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

/**
 * 叉车渲染器：**空实现**（不画东西）。
 *
 * <p>占位贴图已生成，但真模型要等美术 pass。现在实体在世界里看不见 ——
 * 这一条明确记为未完成，别当成已实现。</p>
 */
public class ForkliftRenderer extends EntityRenderer<ForkliftEntity> {
    private static final ResourceLocation TEX =
            ResourceLocation.fromNamespaceAndPath("mi_storage", "textures/entity/forklift.png");

    public ForkliftRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(ForkliftEntity entity) {
        return TEX;
    }
}