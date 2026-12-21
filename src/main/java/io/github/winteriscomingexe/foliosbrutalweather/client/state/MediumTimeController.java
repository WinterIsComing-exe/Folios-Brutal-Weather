package io.github.winteriscomingexe.foliosbrutalweather.client.state;

import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;
import io.github.winteriscomingexe.foliosbrutalweather.core.hazard.MaterialStability;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.CoreSample;

/**
 * Decoupled client-only weather time-scale (1.0 -> 0.02 hover freeze -> 2.2 snap release -> 1.0).
 * Keeps player controls, camera, UI, and FPS silky 60+ while the storm medium suspends in mid-air.
 */
public final class MediumTimeController {
    private static double scale = 1.0;
    private static int freezeHoldTicks = 0;
    private static int releaseSnapTicks = 0;
    private static int cooldownTicks = 0;

    private MediumTimeController() {
    }

    public static void reset() {
        scale = 1.0;
        freezeHoldTicks = 0;
        releaseSnapTicks = 0;
        cooldownTicks = 0;
    }

    public static void triggerManualFreeze(int holdTicks) {
        freezeHoldTicks = Math.max(20, Math.min(120, holdTicks));
        releaseSnapTicks = 0;
    }

    public static void tick(CoreSample sample, long gameTick) {
        if (cooldownTicks > 0) cooldownTicks--;

        if (freezeHoldTicks > 0) {
            freezeHoldTicks--;
            scale = approach(scale, 0.02, 0.35);
            if (freezeHoldTicks == 0) {
                releaseSnapTicks = 18;
            }
            return;
        }

        if (releaseSnapTicks > 0) {
            releaseSnapTicks--;
            scale = approach(scale, 2.20, 0.45);
            return;
        }

        if (sample.hasActiveStorm() && sample.dominantWeather() == WeatherId.HAILSTORM
                && sample.anomalyFactor() >= 0.65) {
            if (MaterialStability.isHailSuspendedPhase(gameTick, true)) {
                scale = approach(scale, 0.02, 0.38);
                return;
            }
            long cycle = Math.floorMod(gameTick, 96L);
            if (cycle >= 82L) {
                scale = approach(scale, 2.35, 0.50);
                return;
            }
        }

        if (sample.hasActiveStorm()
                && sample.anomalyFactor() >= 0.72
                && cooldownTicks == 0
                && (sample.dominantWeather() == WeatherId.ION_STORM
                || sample.dominantWeather() == WeatherId.SUPERCELL_TEMPEST)) {
            if (sample.signatureMoment() && (gameTick % 140L == 0L)) {
                freezeHoldTicks = sample.dominantWeather() == WeatherId.ION_STORM ? 80 : 48;
                cooldownTicks = 260;
                return;
            }
            if (gameTick % 320L == 0L) {
                freezeHoldTicks = 28;
                cooldownTicks = 220;
                return;
            }
        }

        scale = approach(scale, 1.0, 0.14);
    }

    public static double currentScale() {
        return scale;
    }

    public static boolean isSuspended() {
        return scale < 0.25;
    }

    private static double approach(double current, double target, double alpha) {
        return current + (target - current) * alpha;
    }
}
