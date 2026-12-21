package io.github.winteriscomingexe.foliosbrutalweather.client.render.atmosphere;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.WeatherRenderRouter;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.StormRenderTypes;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;
import io.github.winteriscomingexe.foliosbrutalweather.core.visual.AtmospherePalette;
import io.github.winteriscomingexe.foliosbrutalweather.platform.config.ClientVisualConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;

/**
 * Camera-centered, low-poly volumetric storm veil. Kept in the lightning batch so its
 * double-sided triangles share the same shader-safe translucent draw path.
 */
public final class StormVeilRenderer {
    private StormVeilRenderer() {
    }

    public static void render(
            PoseStack poseStack,
            MultiBufferSource buffer,
            WeatherId weather,
            float intensity,
            long gameTick
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || intensity < 0.18f
                || ClientVisualConfig.QUALITY_PRESET.get() == ClientVisualConfig.QualityPreset.POTATO
                || WeatherRenderRouter.resolve(mc) == WeatherRenderRouter.PipelineMode.SAFE_OVERRIDE) {
            return;
        }

        AtmospherePalette.Palette palette = AtmospherePalette.forWeather(weather);
        float alpha = Math.min(0.10f, intensity * 0.065f);
        int rgb = palette.fogRgb();
        float r = ((rgb >> 16) & 255) / 255.0f;
        float g = ((rgb >> 8) & 255) / 255.0f;
        float b = (rgb & 255) / 255.0f;
        float wobble = (float) Math.sin(gameTick * 0.012) * 2.0f;
        VertexConsumer vertices = buffer.getBuffer(StormRenderTypes.STORM_TRANSLUCENT);
        PoseStack.Pose pose = poseStack.last();
        float radius = 72.0f;
        float height = 34.0f + wobble;

        // Two-sided inward-facing canopy wedges; no particles or entity allocations.
        for (int i = 0; i < 8; i++) {
            double a0 = Math.PI * 2.0 * i / 8.0;
            double a1 = Math.PI * 2.0 * (i + 1) / 8.0;
            float x0 = (float) (Math.cos(a0) * radius);
            float z0 = (float) (Math.sin(a0) * radius);
            float x1 = (float) (Math.cos(a1) * radius);
            float z1 = (float) (Math.sin(a1) * radius);
            vertex(vertices, pose, x0, height, z0, r, g, b, alpha);
            vertex(vertices, pose, x1, height, z1, r, g, b, alpha);
            vertex(vertices, pose, 0.0f, -height * 0.45f, 0.0f, r, g, b, alpha * 0.35f);

            vertex(vertices, pose, 0.0f, -height * 0.45f, 0.0f, r, g, b, alpha * 0.35f);
            vertex(vertices, pose, x1, height, z1, r, g, b, alpha);
            vertex(vertices, pose, x0, height, z0, r, g, b, alpha);
        }
    }

    private static void vertex(
            VertexConsumer vertices,
            PoseStack.Pose pose,
            float x, float y, float z,
            float r, float g, float b, float a
    ) {
        vertices.vertex(pose, x, y, z).color(r, g, b, a).endVertex();
    }
}
