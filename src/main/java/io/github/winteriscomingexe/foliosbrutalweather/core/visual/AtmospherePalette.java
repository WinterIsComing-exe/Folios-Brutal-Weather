package io.github.winteriscomingexe.foliosbrutalweather.core.visual;

import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;

/**
 * Pure filmic, desaturated color & fog envelope definitions for all 9 v1.0 weathers.
 * Enforces Chapter 0 readability floors (never neon eye-burn, never opaque nose-tip fog walls).
 */
public final class AtmospherePalette {
    public record Palette(
            int fogRgb,
            int edgeOverlayRgb,
            float maxEdgeAlpha,
            float targetFogNear,
            float targetFogFar,
            float streakR, float streakG, float streakB, float streakAlpha
    ) {}

    public static final float HARD_MIN_FOG_FAR = 18.0f;

    private static final Palette CLEAR = new Palette(
            0xC8DDF0, 0xFFE9BA, 0.00f, 128.0f, 512.0f,
            1.0f, 0.96f, 0.85f, 0.0f
    );
    private static final Palette DOWNPOUR = new Palette(
            0x4A5B6B, 0x3A4E61, 0.14f, 10.0f, 110.0f,
            0.70f, 0.80f, 0.92f, 0.50f
    );
    private static final Palette SUPERCELL = new Palette(
            0x27333D, 0x1E2C38, 0.22f, 6.0f, 76.0f,
            0.76f, 0.86f, 0.98f, 0.62f
    );
    private static final Palette BLIZZARD = new Palette(
            0xAEC0CC, 0xCFE4F5, 0.28f, 4.0f, 24.0f,
            0.94f, 0.97f, 1.00f, 0.72f
    );
    private static final Palette HAIL = new Palette(
            0x46585A, 0x9AD8DC, 0.18f, 8.0f, 72.0f,
            0.90f, 0.98f, 1.00f, 0.78f
    );
    private static final Palette SANDSTORM = new Palette(
            0x9C6B3C, 0xC28342, 0.26f, 3.5f, 22.0f,
            0.88f, 0.66f, 0.38f, 0.72f
    );
    private static final Palette ACID = new Palette(
            0x4B5932, 0x7A9138, 0.24f, 6.0f, 54.0f,
            0.76f, 0.94f, 0.35f, 0.65f
    );
    private static final Palette ASHFALL = new Palette(
            0x3E3530, 0x9A5A32, 0.20f, 6.0f, 46.0f,
            0.92f, 0.56f, 0.26f, 0.68f
    );
    private static final Palette ION = new Palette(
            0x1F2047, 0x38BDF8, 0.22f, 10.0f, 92.0f,
            0.48f, 0.90f, 1.00f, 0.62f
    );

    private AtmospherePalette() {
    }

    public static Palette forWeather(WeatherId id) {
        if (id == null) return CLEAR;
        return switch (id) {
            case CLEAR -> CLEAR;
            case HEAVY_DOWNPOUR -> DOWNPOUR;
            case SUPERCELL_TEMPEST -> SUPERCELL;
            case WHITEOUT_BLIZZARD -> BLIZZARD;
            case HAILSTORM -> HAIL;
            case SANDSTORM_HABOOB -> SANDSTORM;
            case ACID_SQUALL -> ACID;
            case ASHFALL_EMBER -> ASHFALL;
            case ION_STORM -> ION;
        };
    }

    public static float blendFogFar(float vanillaFar, float targetFar, double intensity) {
        float t = (float) Math.max(0.0, Math.min(1.0, intensity));
        float safeTarget = Math.max(HARD_MIN_FOG_FAR, targetFar);
        float cappedTarget = Math.min(vanillaFar, safeTarget);
        return Math.max(HARD_MIN_FOG_FAR, vanillaFar + (cappedTarget - vanillaFar) * t);
    }

    public static float blendFogNear(float vanillaNear, float targetNear, double intensity, float resolvedFar) {
        float t = (float) Math.max(0.0, Math.min(1.0, intensity));
        float blended = vanillaNear + (targetNear - vanillaNear) * t;
        return Math.max(0.0f, Math.min(resolvedFar * 0.65f, blended));
    }

    public static float clampOverlayAlpha(float rawAlpha) {
        if (Float.isNaN(rawAlpha) || rawAlpha <= 0.0f) return 0.0f;
        return Math.min(0.32f, rawAlpha);
    }
}
