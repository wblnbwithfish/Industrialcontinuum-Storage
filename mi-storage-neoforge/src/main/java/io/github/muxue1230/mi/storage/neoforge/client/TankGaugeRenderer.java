package io.github.muxue1230.mi.storage.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.muxue1230.mi.storage.neoforge.cryo.CryoTankBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.gas.GasHolderBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.sphere.SphereTankBlockEntity;
import io.github.muxue1230.mi.storage.neoforge.tank.AtmTankBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import org.jetbrains.annotations.Nullable;

/**
 * 储罐液位/状态视镜渲染器（{@link AtmTankBlockEntity}、{@link GasHolderBlockEntity}、
 * {@link CryoTankBlockEntity}、{@link SphereTankBlockEntity}）：
 * 在控制器四面绘制工业液位视镜与状态指示灯。
 */
public class TankGaugeRenderer<T extends BlockEntity> implements BlockEntityRenderer<T> {
    public TankGaugeRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(T be, float partialTick, PoseStack poseStack, MultiBufferSource buffer,
                       int packedLight, int packedOverlay) {
        ResourceLocation fluidId = null;
        float fill = 0.0F;
        boolean showStatusLed = false;
        boolean formed = true;
        boolean ruptured = false;
        int defaultColor = 0xFF3B82F6;

        if (be instanceof AtmTankBlockEntity atm) {
            fluidId = atm.displayFluidId();
            fill = atm.displayFill();
            defaultColor = 0xFF3B82F6;
        } else if (be instanceof GasHolderBlockEntity gas) {
            fluidId = gas.displayFluidId();
            fill = gas.displayFill();
            defaultColor = 0xFFEAB308;
        } else if (be instanceof CryoTankBlockEntity cryo) {
            fluidId = cryo.displayFluidId();
            fill = cryo.displayFill();
            defaultColor = 0xFF38BDF8;
        } else if (be instanceof SphereTankBlockEntity sphere) {
            fluidId = sphere.displayFluidId();
            fill = sphere.displayFill();
            showStatusLed = true;
            formed = sphere.displayFormed();
            ruptured = sphere.displayRuptured();
            defaultColor = 0xFF22C55E;
        }

        int liquidColor = resolveColor(fluidId, ruptured, formed, defaultColor);
        VertexConsumer vc = buffer.getBuffer(RenderType.gui());
        PoseStack.Pose pose = poseStack.last();

        float clampedFill = Math.min(1.0F, Math.max(0.0F, fill));
        float fillTop = clampedFill > 0.0F ? 0.17F + Math.max(0.03F, 0.66F * clampedFill) : 0.17F;

        // 北(-Z)、南(+Z)、西(-X)、东(+X) 四面工业视镜框与液柱
        drawSightGlassNorth(vc, pose, clampedFill, fillTop, liquidColor, showStatusLed, formed, ruptured);
        drawSightGlassSouth(vc, pose, clampedFill, fillTop, liquidColor, showStatusLed, formed, ruptured);
        drawSightGlassWest(vc, pose, clampedFill, fillTop, liquidColor, showStatusLed, formed, ruptured);
        drawSightGlassEast(vc, pose, clampedFill, fillTop, liquidColor, showStatusLed, formed, ruptured);
    }

    private static int resolveColor(@Nullable ResourceLocation fluidId, boolean ruptured, boolean formed,
                                    int fallbackColor) {
        if (ruptured) {
            return 0xFFEF4444;
        }
        if (!formed) {
            return 0xFF6B7280;
        }
        if (fluidId == null) {
            return fallbackColor;
        }
        Fluid fluid = BuiltInRegistries.FLUID.get(fluidId);
        if (fluid != Fluids.EMPTY) {
            int tint = IClientFluidTypeExtensions.of(fluid).getTintColor();
            if ((tint & 0x00FFFFFF) != 0 && (tint & 0x00FFFFFF) != 0x00FFFFFF) {
                return (0xFF << 24) | (tint & 0x00FFFFFF);
            }
        }
        String path = fluidId.getPath();
        if (path.contains("lava")) {
            return 0xFFEA580C;
        }
        if (path.contains("water")) {
            return 0xFF2563EB;
        }
        if (path.contains("cryo") || path.contains("liquid_")) {
            return 0xFF38BDF8;
        }
        if (path.contains("steam") || path.contains("gas") || path.contains("hydrogen") || path.contains("oxygen")) {
            return 0xFFFACC15;
        }
        return fallbackColor;
    }

    private static void drawSightGlassNorth(VertexConsumer vc, PoseStack.Pose pose,
                                            float fill, float fillTop, int color,
                                            boolean showStatusLed, boolean formed, boolean ruptured) {
        float zBg = -0.003F;
        float zFg = -0.005F;
        quadNorth(vc, pose, 0.40F, 0.15F, 0.60F, 0.85F, zBg, 0xFF14181F);
        if (fill > 0.0F) {
            quadNorth(vc, pose, 0.43F, 0.17F, 0.57F, fillTop, zFg, color);
        }
        if (showStatusLed) {
            int led = ruptured ? 0xFFEF4444 : (formed ? 0xFF22C55E : 0xFFF59E0B);
            quadNorth(vc, pose, 0.42F, 0.88F, 0.58F, 0.94F, zFg, led);
        }
    }

    private static void drawSightGlassSouth(VertexConsumer vc, PoseStack.Pose pose,
                                            float fill, float fillTop, int color,
                                            boolean showStatusLed, boolean formed, boolean ruptured) {
        float zBg = 1.003F;
        float zFg = 1.005F;
        quadSouth(vc, pose, 0.40F, 0.15F, 0.60F, 0.85F, zBg, 0xFF14181F);
        if (fill > 0.0F) {
            quadSouth(vc, pose, 0.43F, 0.17F, 0.57F, fillTop, zFg, color);
        }
        if (showStatusLed) {
            int led = ruptured ? 0xFFEF4444 : (formed ? 0xFF22C55E : 0xFFF59E0B);
            quadSouth(vc, pose, 0.42F, 0.88F, 0.58F, 0.94F, zFg, led);
        }
    }

    private static void drawSightGlassWest(VertexConsumer vc, PoseStack.Pose pose,
                                           float fill, float fillTop, int color,
                                           boolean showStatusLed, boolean formed, boolean ruptured) {
        float xBg = -0.003F;
        float xFg = -0.005F;
        quadWest(vc, pose, xBg, 0.15F, 0.40F, 0.85F, 0.60F, 0xFF14181F);
        if (fill > 0.0F) {
            quadWest(vc, pose, xFg, 0.17F, 0.43F, fillTop, 0.57F, color);
        }
        if (showStatusLed) {
            int led = ruptured ? 0xFFEF4444 : (formed ? 0xFF22C55E : 0xFFF59E0B);
            quadWest(vc, pose, xFg, 0.88F, 0.42F, 0.94F, 0.58F, led);
        }
    }

    private static void drawSightGlassEast(VertexConsumer vc, PoseStack.Pose pose,
                                           float fill, float fillTop, int color,
                                           boolean showStatusLed, boolean formed, boolean ruptured) {
        float xBg = 1.003F;
        float xFg = 1.005F;
        quadEast(vc, pose, xBg, 0.15F, 0.40F, 0.85F, 0.60F, 0xFF14181F);
        if (fill > 0.0F) {
            quadEast(vc, pose, xFg, 0.17F, 0.43F, fillTop, 0.57F, color);
        }
        if (showStatusLed) {
            int led = ruptured ? 0xFFEF4444 : (formed ? 0xFF22C55E : 0xFFF59E0B);
            quadEast(vc, pose, xFg, 0.88F, 0.42F, 0.94F, 0.58F, led);
        }
    }

    static void quadNorth(VertexConsumer vc, PoseStack.Pose pose,
                          float x1, float y1, float x2, float y2, float z, int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        vc.addVertex(pose, x2, y1, z).setColor(r, g, b, a);
        vc.addVertex(pose, x1, y1, z).setColor(r, g, b, a);
        vc.addVertex(pose, x1, y2, z).setColor(r, g, b, a);
        vc.addVertex(pose, x2, y2, z).setColor(r, g, b, a);
    }

    static void quadSouth(VertexConsumer vc, PoseStack.Pose pose,
                          float x1, float y1, float x2, float y2, float z, int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        vc.addVertex(pose, x1, y1, z).setColor(r, g, b, a);
        vc.addVertex(pose, x2, y1, z).setColor(r, g, b, a);
        vc.addVertex(pose, x2, y2, z).setColor(r, g, b, a);
        vc.addVertex(pose, x1, y2, z).setColor(r, g, b, a);
    }

    static void quadWest(VertexConsumer vc, PoseStack.Pose pose,
                         float x, float y1, float z1, float y2, float z2, int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        vc.addVertex(pose, x, y1, z1).setColor(r, g, b, a);
        vc.addVertex(pose, x, y1, z2).setColor(r, g, b, a);
        vc.addVertex(pose, x, y2, z2).setColor(r, g, b, a);
        vc.addVertex(pose, x, y2, z1).setColor(r, g, b, a);
    }

    static void quadEast(VertexConsumer vc, PoseStack.Pose pose,
                         float x, float y1, float z1, float y2, float z2, int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        vc.addVertex(pose, x, y1, z2).setColor(r, g, b, a);
        vc.addVertex(pose, x, y1, z1).setColor(r, g, b, a);
        vc.addVertex(pose, x, y2, z1).setColor(r, g, b, a);
        vc.addVertex(pose, x, y2, z2).setColor(r, g, b, a);
    }
}
