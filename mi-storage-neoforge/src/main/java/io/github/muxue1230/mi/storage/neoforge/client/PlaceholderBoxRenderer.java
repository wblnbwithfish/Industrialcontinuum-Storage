package io.github.muxue1230.mi.storage.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * 占位实体渲染：用实体贴图贴一个长方体（真模型留待美术 pass，但至少世界里看得见）。
 *
 * <p>盒子从脚底 y=0 长到 y=height，水平以原点为中心；每面 0..1 UV 整张贴图。</p>
 */
final class PlaceholderBoxRenderer {
    private PlaceholderBoxRenderer() {}

    static void render(PoseStack poseStack, MultiBufferSource buffer, int light, ResourceLocation texture,
                       float halfWidth, float height, float halfLength) {
        VertexConsumer vc = buffer.getBuffer(RenderType.entityCutoutNoCull(texture));
        PoseStack.Pose pose = poseStack.last();
        float x1 = -halfWidth;
        float x2 = halfWidth;
        float y1 = 0.0F;
        float y2 = height;
        float z1 = -halfLength;
        float z2 = halfLength;
        // 北 / 南 / 西 / 东 / 顶 / 底
        face(vc, pose, light, x1, y1, z1, x2, y1, z1, x2, y2, z1, x1, y2, z1, 0, 0, -1);
        face(vc, pose, light, x2, y1, z2, x1, y1, z2, x1, y2, z2, x2, y2, z2, 0, 0, 1);
        face(vc, pose, light, x1, y1, z2, x1, y1, z1, x1, y2, z1, x1, y2, z2, -1, 0, 0);
        face(vc, pose, light, x2, y1, z1, x2, y1, z2, x2, y2, z2, x2, y2, z1, 1, 0, 0);
        face(vc, pose, light, x1, y2, z2, x2, y2, z2, x2, y2, z1, x1, y2, z1, 0, 1, 0);
        face(vc, pose, light, x1, y1, z1, x2, y1, z1, x2, y1, z2, x1, y1, z2, 0, -1, 0);
    }

    private static void face(VertexConsumer vc, PoseStack.Pose pose, int light,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz,
                             float nx, float ny, float nz) {
        vc.addVertex(pose, ax, ay, az).setColor(255, 255, 255, 255).setUv(0.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, bx, by, bz).setColor(255, 255, 255, 255).setUv(1.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, cx, cy, cz).setColor(255, 255, 255, 255).setUv(1.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, dx, dy, dz).setColor(255, 255, 255, 255).setUv(0.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }
}
