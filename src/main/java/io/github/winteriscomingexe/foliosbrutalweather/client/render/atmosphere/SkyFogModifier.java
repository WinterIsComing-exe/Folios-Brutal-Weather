package io.github.winteriscomingexe.foliosbrutalweather.client.render.atmosphere;

import io.github.winteriscomingexe.foliosbrutalweather.client.render.WeatherRenderRouter;
import io.github.winteriscomingexe.foliosbrutalweather.client.state.ClientWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.CoreSample;
import io.github.winteriscomingexe.foliosbrutalweather.core.visual.AtmospherePalette;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.material.FogType;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * Filmic fog color & density overrides for Pipeline A (Vanilla/Sodium/Fabulous!).
 * Skips aggressive RenderFog overrides under Iris shaders (where StormVeilRenderer + HUD edge
 * overlays guarantee identical storm mood across every shaderpack without glitches).
 */
public final class SkyFogModifier {
    private SkyFogModifier() {
    }

    public static void onComputeFogColor(ViewportEvent.ComputeFogColor event) {
        if (event.getCamera().getFluidInCamera() != FogType.NONE) return;
        CoreSample sample = ClientWeatherState.currentTarget();
        double intensity = ClientWeatherState.smoothIntensity();
        if (!sample.hasActiveStorm() || intensity <= 0.02 || sample.dominantWeather() == WeatherId.CLEAR) return;

        AtmospherePalette.Palette pal = AtmospherePalette.forWeather(sample.dominantWeather());
        float t = (float) Math.min(0.88, intensity * (sample.inEye() ? 0.35 : 0.88));
        float tr = ((pal.fogRgb() >> 16) & 255) / 255.0f;
        float tg = ((pal.fogRgb() >> 8) & 255) / 255.0f;
        float tb = (pal.fogRgb() & 255) / 255.0f;

        event.setRed(event.getRed() + (tr - event.getRed()) * t);
        event.setGreen(event.getGreen() + (tg - event.getGreen()) * t);
        event.setBlue(event.getBlue() + (tb - event.getBlue()) * t);
    }

    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (event.getCamera().getFluidInCamera() != FogType.NONE) return;
        Minecraft mc = Minecraft.getInstance();
        if (WeatherRenderRouter.resolve(mc) == WeatherRenderRouter.PipelineMode.IRIS_ACTIVE) {
            return;
        }
        CoreSample sample = ClientWeatherState.currentTarget();
        double intensity = ClientWeatherState.smoothIntensity();
        if (!sample.hasActiveStorm() || intensity <= 0.04 || sample.dominantWeather() == WeatherId.CLEAR) return;

        AtmospherePalette.Palette pal = AtmospherePalette.forWeather(sample.dominantWeather());
        double effective = sample.inEye() ? intensity * 0.25 : intensity;
        float far = AtmospherePalette.blendFogFar(event.getFarPlaneDistance(), pal.targetFogFar(), effective);
        float near = AtmospherePalette.blendFogNear(event.getNearPlaneDistance(), pal.targetFogNear(), effective, far);

        event.setNearPlaneDistance(near);
        event.setFarPlaneDistance(far);
        event.setCanceled(true);
    }
}
