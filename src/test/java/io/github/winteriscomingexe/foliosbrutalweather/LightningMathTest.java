package io.github.winteriscomingexe.foliosbrutalweather;

import io.github.winteriscomingexe.foliosbrutalweather.core.lightning.BoltGeometryBuilder;
import io.github.winteriscomingexe.foliosbrutalweather.core.lightning.BoltStyle;
import io.github.winteriscomingexe.foliosbrutalweather.core.lightning.LightningEnvelope;
import io.github.winteriscomingexe.foliosbrutalweather.core.lightning.StrikeBudgetManager;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LightningMathTest {
    @Test
    void geometryIsDeterministicAndStaysInsideCallerBuffers() {
        float[] sx = new float[64];
        float[] sy = new float[64];
        float[] sz = new float[64];
        float[] ex = new float[64];
        float[] ey = new float[64];
        float[] ez = new float[64];
        byte[] depth = new byte[64];
        byte[] chain = new byte[64];
        float[] sx2 = new float[64];
        float[] sy2 = new float[64];
        float[] sz2 = new float[64];
        float[] ex2 = new float[64];
        float[] ey2 = new float[64];
        float[] ez2 = new float[64];
        byte[] depth2 = new byte[64];
        byte[] chain2 = new byte[64];

        int count = BoltGeometryBuilder.build(BoltStyle.GROUND_STRIKE, 1234L, 96.0f, 20.0f,
                sx, sy, sz, ex, ey, ez, depth, chain, 0, 64);
        int duplicate = BoltGeometryBuilder.build(BoltStyle.GROUND_STRIKE, 1234L, 96.0f, 20.0f,
                sx2, sy2, sz2, ex2, ey2, ez2, depth2, chain2, 0, 64);
        assertTrue(count > 0 && count <= 64);
        assertEquals(count, duplicate);
        for (int i = 0; i < count; i++) {
            assertEquals(sx[i], sx2[i]);
            assertEquals(sy[i], sy2[i]);
            assertEquals(sz[i], sz2[i]);
            assertEquals(ex[i], ex2[i]);
            assertEquals(ey[i], ey2[i]);
            assertEquals(ez[i], ez2[i]);
        }
    }

    @Test
    void pulseEnvelopeHasBoundedPeakAndCoolingTail() {
        assertTrue(LightningEnvelope.brightness(0.0f, false) >= 0.0f);
        assertEquals(1.30f, LightningEnvelope.brightness(0.10f, false), 1e-6f);
        assertTrue(LightningEnvelope.brightness(1.0f, false) < 0.01f);
        assertEquals(1.0f, LightningEnvelope.revealFraction(0.12f), 1e-6f);
    }

    @Test
    void perPlayerBudgetResetsAfterItsWindow() {
        StrikeBudgetManager budget = new StrikeBudgetManager();
        UUID player = UUID.randomUUID();
        for (int i = 0; i < 6; i++) {
            assertTrue(budget.tryConsume(player, 100L + i));
        }
        assertTrue(!budget.tryConsume(player, 105L));
        assertTrue(budget.tryConsume(player, 120L));
        budget.removePlayer(player);
        assertTrue(budget.tryConsume(player, 121L));
    }
}
