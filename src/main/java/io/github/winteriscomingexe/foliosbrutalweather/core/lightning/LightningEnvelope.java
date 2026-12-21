package io.github.winteriscomingexe.foliosbrutalweather.core.lightning;

/**
 * Zero-allocation 4-stage real lightning pulse curve:
 * Stepped Leader -> Return Stroke -> Micro-Restrike Flicker -> Afterburn / Ghost Fracture.
 */
public final class LightningEnvelope {
    private LightningEnvelope() {
    }

    /**
     * @param age01       normalized progress in [0, 1]
     * @param ghostFreeze true if this bolt lingers sharply as a Rupture sky fracture
     * @return brightness multiplier in [0, 1.35]
     */
    public static float brightness(float age01, boolean ghostFreeze) {
        float t = Math.max(0.0f, Math.min(1.0f, age01));
        if (t < 0.08f) {
            // Stage 1: stepped leader creeping along path
            return 0.25f + (t / 0.08f) * 0.35f;
        }
        if (t < 0.16f) {
            // Stage 2: blinding return stroke peak
            return 1.30f;
        }
        if (t < 0.36f) {
            // Stage 3: rapid ionized micro-restrike flicker on the same channel
            float sub = (t - 0.16f) / 0.20f;
            float pulse = (float) Math.abs(Math.sin(sub * Math.PI * 3.0f));
            return 0.42f + 0.72f * pulse * (1.0f - sub * 0.45f);
        }
        // Stage 4: normal cooling trail OR lingering luminous ghost fracture
        float tail = (t - 0.36f) / 0.64f;
        if (ghostFreeze) {
            if (tail < 0.68f) {
                return 0.78f + 0.08f * (float) Math.sin(tail * 28.0f);
            }
            float fade = (tail - 0.68f) / 0.32f;
            return Math.max(0.0f, 0.78f * (1.0f - fade * fade));
        }
        float fade = 1.0f - tail;
        return Math.max(0.0f, 0.55f * fade * fade);
    }

    /**
     * Fraction of trunk segments revealed during the leader stage (gives downward/upward sweep feel).
     */
    public static float revealFraction(float age01) {
        if (age01 >= 0.09f) return 1.0f;
        return Math.max(0.15f, age01 / 0.09f);
    }
}
