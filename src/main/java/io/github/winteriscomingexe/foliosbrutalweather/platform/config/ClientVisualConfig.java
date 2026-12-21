package io.github.winteriscomingexe.foliosbrutalweather.platform.config;

import io.github.winteriscomingexe.foliosbrutalweather.FoliosBrutalWeather;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Local per-player visual, audio, compat, and accessibility configuration (never synced from server).
 */
public final class ClientVisualConfig {
    public enum QualityPreset {
        POTATO,
        BALANCED,
        CINEMATIC,
        CHAOS
    }

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.EnumValue<QualityPreset> QUALITY_PRESET;
    public static final ModConfigSpec.BooleanValue FORCE_SAFE_PIPELINE;
    public static final ModConfigSpec.DoubleValue EDGE_OVERLAY_OPACITY;
    public static final ModConfigSpec.BooleanValue YIELD_TO_PARTICLE_RAIN;

    public static final ModConfigSpec.DoubleValue FLASH_INTENSITY;
    public static final ModConfigSpec.BooleanValue NO_FLASH_MODE;
    public static final ModConfigSpec.DoubleValue CAMERA_SHAKE_SCALE;

    public static final ModConfigSpec.DoubleValue WEATHER_VOLUME;

    public static final ModConfigSpec SPEC;

    static {
        BUILDER.comment("Visual density and shader safety controls.")
                .push("visuals");
        QUALITY_PRESET = BUILDER
                .comment("Bolt, particle, and veil budget preset (use POTATO for low-end laptops).")
                .defineEnum("qualityPreset", QualityPreset.BALANCED);
        FORCE_SAFE_PIPELINE = BUILDER
                .comment("Force conservative shader-safe rendering regardless of Iris auto-detection.")
                .define("forceSafePipeline", false);
        EDGE_OVERLAY_OPACITY = BUILDER
                .comment("Strength of subtle edge-only frost/dust/storm bezel overlays (0.0 = off).")
                .defineInRange("edgeOverlayOpacity", 0.85, 0.0, 1.0);
        YIELD_TO_PARTICLE_RAIN = BUILDER
                .comment("Yield ordinary Heavy Downpour streaks when Particle Rain is installed.")
                .define("yieldToParticleRain", true);
        BUILDER.pop();

        BUILDER.comment("Photosensitivity and motion-comfort safeguards.")
                .push("accessibility");
        FLASH_INTENSITY = BUILDER
                .comment("Maximum brightness scalar for lightning screen-exposure flashes (0.0 to 1.0).")
                .defineInRange("flashIntensity", 0.85, 0.0, 1.0);
        NO_FLASH_MODE = BUILDER
                .comment("Suppress screen-wide exposure flashes while keeping lightning bolts crisp.")
                .define("noFlashMode", false);
        CAMERA_SHAKE_SCALE = BUILDER
                .comment("Intensity scalar for rare low-frequency thunder and wind bumps (0.0 = off).")
                .defineInRange("cameraShakeScale", 0.5, 0.0, 1.0);
        BUILDER.pop();

        BUILDER.comment("Local weather soundscape settings.")
                .push("audio");
        WEATHER_VOLUME = BUILDER
                .comment("Master volume multiplier for Folio's Brutal Weather audio layers.")
                .defineInRange("weatherVolume", 1.0, 0.0, 1.0);
        BUILDER.pop();

        SPEC = BUILDER.build();
    }

    private ClientVisualConfig() {
    }

    public static void validateAndLog() {
        FoliosBrutalWeather.LOGGER.debug(
                "ClientVisualConfig ready: preset={}, forceSafe={}, overlay={}, yieldPR={}, flashIntensity={}, noFlash={}, shake={}, volume={}",
                QUALITY_PRESET.get(), FORCE_SAFE_PIPELINE.get(), EDGE_OVERLAY_OPACITY.get(),
                YIELD_TO_PARTICLE_RAIN.get(), FLASH_INTENSITY.get(), NO_FLASH_MODE.get(),
                CAMERA_SHAKE_SCALE.get(), WEATHER_VOLUME.get()
        );
    }
}
