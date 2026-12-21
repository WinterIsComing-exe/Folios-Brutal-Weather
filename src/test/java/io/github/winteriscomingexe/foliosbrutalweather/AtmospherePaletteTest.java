package io.github.winteriscomingexe.foliosbrutalweather;

import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;
import io.github.winteriscomingexe.foliosbrutalweather.core.visual.AtmospherePalette;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AtmospherePaletteTest {
    @Test
    void fogBlendPreservesMinimumDistanceAndNearPlaneOrdering() {
        float far = AtmospherePalette.blendFogFar(256.0f, 2.0f, 1.0);
        float near = AtmospherePalette.blendFogNear(0.0f, 20.0f, 1.0, far);
        assertEquals(AtmospherePalette.HARD_MIN_FOG_FAR, far);
        assertTrue(near >= 0.0f);
        assertTrue(near <= far * 0.65f);
    }

    @Test
    void overlayAlphaHasHardLegibilityCap() {
        assertEquals(0.32f, AtmospherePalette.clampOverlayAlpha(1.0f));
        assertEquals(0.0f, AtmospherePalette.clampOverlayAlpha(Float.NaN));
        assertTrue(AtmospherePalette.forWeather(WeatherId.WHITEOUT_BLIZZARD).maxEdgeAlpha() <= 0.32f);
    }
}
