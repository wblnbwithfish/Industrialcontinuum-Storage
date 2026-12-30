package io.github.muxue1230.mi.storage.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * 多部件 3D 实体盒子渲染助手：按 64x64（4x4 个 16x16 分区）实体图集精确映射 UV，
 * 供 {@link ForkliftRenderer} 与 {@link AgvRenderer} 组装工业机械轮廓。
 */
final class PlaceholderBoxRenderer {
    private static final float TILE_STEP = 0.25F;
    private static final float UV_EPS = 0.002F;

    private PlaceholderBoxRenderer() {}

    /** 兼容旧单盒渲染（整张贴图 0..1 UV）。 */
    static void render(PoseStack poseStack, MultiBufferSource buffer, int light, ResourceLocation texture,
                       float halfWidth, float height, float halfLength) {
        VertexConsumer vc = buffer.getBuffer(RenderType.entityCutoutNoCull(texture));
        box(vc, poseStack.last(), light, -halfWidth, 0.0F, -halfLength, halfWidth, height, halfLength,
                0.0F, 0.0F, 1.0F, 1.0F);
    }

    /** 按 4x4 图集中的第 {@code (tileX, tileY)} 个 16x16 分区渲染任意长方体部件。 */
    static void part(VertexConsumer vc, PoseStack.Pose pose, int light,
                     float x1, float y1, float z1, float x2, float y2, float z2,
                     int tileX, int tileY) {
        float u0 = tileX * TILE_STEP + UV_EPS;
        float v0 = tileY * TILE_STEP + UV_EPS;
        float u1 = (tileX + 1) * TILE_STEP - UV_EPS;
        float v1 = (tileY + 1) * TILE_STEP - UV_EPS;
        box(vc, pose, light, x1, y1, z1, x2, y2, z2, u0, v0, u1, v1);
    }

    private static void box(VertexConsumer vc, PoseStack.Pose pose, int light,
                            float x1, float y1, float z1, float x2, float y2, float z2,
                            float u0, float v0, float u1, float v1) {
        // 北(-Z) / 南(+Z) / 西(-X) / 东(+X) / 顶(+Y) / 底(-Y)
        face(vc, pose, light, x1, y1, z1, x2, y1, z1, x2, y2, z1, x1, y2, z1, 0, 0, -1, u0, v0, u1, v1);
        face(vc, pose, light, x2, y1, z2, x1, y1, z2, x1, y2, z2, x2, y2, z2, 0, 0, 1, u0, v0, u1, v1);
        face(vc, pose, light, x1, y1, z2, x1, y1, z1, x1, y2, z1, x1, y2, z2, -1, 0, 0, u0, v0, u1, v1);
        face(vc, pose, light, x2, y1, z1, x2, y1, z2, x2, y2, z2, x2, y2, z1, 1, 0, 0, u0, v0, u1, v1);
        face(vc, pose, light, x1, y2, z2, x2, y2, z2, x2, y2, z1, x1, y2, z1, 0, 1, 0, u0, v0, u1, v1);
        face(vc, pose, light, x1, y1, z1, x2, y1, z1, x2, y1, z2, x1, y1, z2, 0, -1, 0, u0, v0, u1, v1);
    }

    private static void face(VertexConsumer vc, PoseStack.Pose pose, int light,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz,
                             float nx, float ny, float nz,
                             float u0, float v0, float u1, float v1) {
        vc.addVertex(pose, ax, ay, az).setColor(255, 255, 255, 255).setUv(u0, v1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, bx, by, bz).setColor(255, 255, 255, 255).setUv(u1, v1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, cx, cy, cz).setColor(255, 255, 255, 255).setUv(u1, v0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, dx, dy, dz).setColor(255, 255, 255, 255).setUv(u0, v0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }
}
