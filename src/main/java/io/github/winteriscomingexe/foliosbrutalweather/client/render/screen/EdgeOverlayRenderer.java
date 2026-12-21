package io.github.winteriscomingexe.foliosbrutalweather.client.render.screen;

import io.github.winteriscomingexe.foliosbrutalweather.client.state.ClientWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.CoreSample;
import io.github.winteriscomingexe.foliosbrutalweather.core.visual.AtmospherePalette;
import io.github.winteriscomingexe.foliosbrutalweather.platform.config.ClientVisualConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Strictly edge-hugging atmospheric bezel vignette (ZERO center crosshair water-streaks!).
 * Renders post-composite so frost, storm mood & sulfur rim appear identically over Iris shaders.
 */
public final class EdgeOverlayRenderer {
    private EdgeOverlayRenderer() {
    }

    public static void renderPostComposite(GuiGraphics graphics) {
        float userScale = ClientVisualConfig.EDGE_OVERLAY_OPACITY.get().floatValue();
        if (userScale <= 0.01f) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        CoreSample sample = ClientWeatherState.currentTarget();
        double intensity = ClientWeatherState.smoothIntensity();
        if (!sample.hasActiveStorm() || intensity <= 0.05 || sample.dominantWeather() == WeatherId.CLEAR) return;

        AtmospherePalette.Palette pal = AtmospherePalette.forWeather(sample.dominantWeather());
        if (pal.maxEdgeAlpha() <= 0.005f) return;

        float indoorFade = ClientWeatherState.localShelter().isDeepIndoor() ? 0.12f
                : (ClientWeatherState.localShelter().isDryFromVerticalRain() ? 0.35f : 1.0f);
        float screenFade = mc.screen == null ? 1.0f : 0.25f;
        float alpha = AtmospherePalette.clampOverlayAlpha(
                (float) (pal.maxEdgeAlpha() * intensity * indoorFade * userScale * screenFade
                        * (sample.inEye() ? 0.25 : 1.0))
        );
        if (alpha <= 0.005f) return;

        int w = graphics.guiWidth();
        int h = graphics.guiHeight();
        int bandY = Math.max(16, Math.round(h * 0.18f));
        int bandX = Math.max(20, Math.round(w * 0.14f));
        int solid = ((int) (alpha * 255.0f) << 24) | (pal.edgeOverlayRgb() & 0xFFFFFF);
        int clear = pal.edgeOverlayRgb() & 0xFFFFFF;

        // Top & bottom thin edge gradients (crosshair center remains 100% untouched!).
        graphics.fillGradient(0, 0, w, bandY, solid, clear);
        graphics.fillGradient(0, h - bandY, w, h, clear, solid);

        // Left & right soft stepped side bezels
        int steps = 4;
        int stepW = Math.max(4, bandX / steps);
        for (int i = 0; i < steps; i++) {
            float f = (1.0f - (float) i / steps);
            int a = ((int) (alpha * f * f * 180.0f) << 24) | (pal.edgeOverlayRgb() & 0xFFFFFF);
            graphics.fill(i * stepW, 0, (i + 1) * stepW, h, a);
            graphics.fill(w - (i + 1) * stepW, 0, w - i * stepW, h, a);
        }
    }
}
