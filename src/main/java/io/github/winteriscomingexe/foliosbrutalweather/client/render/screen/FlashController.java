package io.github.winteriscomingexe.foliosbrutalweather.client.render.screen;

import io.github.winteriscomingexe.foliosbrutalweather.client.state.ClientWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.platform.config.ClientVisualConfig;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Post-composite exposure flash (universal across Vanilla, Sodium, Fabulous!, and Iris shaders).
 * Zero chunk-light rebuilds, strict photosensitivity rate cap, and capped max alpha for HUD legibility.
 */
public final class FlashController {
    private static final float MAX_HUD_ALPHA = 0.26f;
    private static final long MIN_TICKS_BETWEEN_FLASHES = 10L;

    private static float intensity = 0.0f;
    private static int colorRgb = 0xE6F4FF;
    private static long lastPulseTick = -100L;

    private FlashController() {
    }

    public static void reset() {
        intensity = 0.0f;
        lastPulseTick = -100L;
    }

    public static void trigger(float strength, int rgb, long gameTick) {
        if (ClientVisualConfig.NO_FLASH_MODE.get()) return;
        if (ClientWeatherState.localShelter().blocksSkyFlash()) return;
        if (gameTick - lastPulseTick < MIN_TICKS_BETWEEN_FLASHES) return;

        float configScale = ClientVisualConfig.FLASH_INTENSITY.get().floatValue();
        float clamped = Math.max(0.0f, Math.min(1.0f, strength * configScale));
        if (clamped > intensity) {
            intensity = clamped;
            colorRgb = rgb & 0xFFFFFF;
            lastPulseTick = gameTick;
        }
    }

    public static void tickDecay(float dtTicks) {
        if (intensity <= 0.002f) {
            intensity = 0.0f;
            return;
        }
        float safeDt = Math.max(0.0f, Math.min(4.0f, dtTicks));
        intensity *= (float) Math.pow(0.58, safeDt);
    }

    public static float currentIntensity() {
        return intensity;
    }

    public static void renderPostComposite(GuiGraphics graphics, DeltaTracker deltaTracker) {
        if (intensity <= 0.005f) return;
        if (ClientVisualConfig.NO_FLASH_MODE.get()) {
            intensity = 0.0f;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        float screenFade = mc.screen == null ? 1.0f : 0.25f;
        float alpha = Math.min(MAX_HUD_ALPHA, intensity * MAX_HUD_ALPHA) * screenFade;
        int argb = ((int) (alpha * 255.0f) << 24) | colorRgb;
        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), argb);
    }
}
