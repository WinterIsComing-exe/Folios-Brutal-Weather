package io.github.winteriscomingexe.foliosbrutalweather.core.state;

import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;

/**
 * Stateless analytical moving storm front evaluated in O(1) arithmetic.
 * All world coordinates remain double precision until camera-relative subtraction on the client.
 */
public record StormCore(
        long coreId,
        WeatherId weatherId,
        long seed,
        boolean signatureMoment,
        double originX,
        double originZ,
        double velX,
        double velZ,
        long birthTick,
        long lifetimeTicks,
        double coreRadius,
        double falloffRadius,
        double headingAngle,
        double ellipseRatio,
        boolean hasEye,
        double eyeRatio,
        int phaseOverrideOrdinal,
        double anomalyOverride,
        boolean frozen,
        long frozenTick,
        double baseIntensity,
        long fastClearStartTick
) {
    public record Center(double x, double z) {}

    public record LocalEvaluation(
            StormCore core,
            WeatherPhase phase,
            double intensity,
            double anomalyFactor,
            boolean inEye,
            double distToCenter,
            double dirToCenterX,
            double dirToCenterZ
    ) {}

    private static final long FAST_CLEAR_DURATION_TICKS = 160L;

    public StormCore {
        lifetimeTicks = Math.max(200L, lifetimeTicks);
        coreRadius = Math.max(32.0, coreRadius);
        falloffRadius = Math.max(coreRadius + 32.0, falloffRadius);
        ellipseRatio = Math.max(1.0, Math.min(3.5, ellipseRatio));
        eyeRatio = Math.max(0.05, Math.min(0.45, eyeRatio));
        baseIntensity = WeatherPhase.clamp01(baseIntensity);
    }

    public long effectiveTick(long gameTick) {
        return frozen ? frozenTick : gameTick;
    }

    public Center centerAt(long gameTick) {
        long dt = Math.max(0L, effectiveTick(gameTick) - birthTick);
        return new Center(originX + velX * dt, originZ + velZ * dt);
    }

    public double progressAt(long gameTick) {
        if (phaseOverrideOrdinal >= 0 && phaseOverrideOrdinal < WeatherPhase.values().length) {
            return WeatherPhase.values()[phaseOverrideOrdinal].midpointProgress();
        }
        long dt = Math.max(0L, effectiveTick(gameTick) - birthTick);
        return WeatherPhase.clamp01((double) dt / (double) lifetimeTicks);
    }

    public WeatherPhase phaseAt(long gameTick) {
        if (fastClearStartTick >= 0L) {
            return gameTick - fastClearStartTick >= FAST_CLEAR_DURATION_TICKS
                    ? WeatherPhase.EXPIRED
                    : WeatherPhase.CLEARING;
        }
        if (phaseOverrideOrdinal >= 0 && phaseOverrideOrdinal < WeatherPhase.values().length) {
            return WeatherPhase.values()[phaseOverrideOrdinal];
        }
        long dt = Math.max(0L, effectiveTick(gameTick) - birthTick);
        if (dt >= lifetimeTicks) {
            return WeatherPhase.EXPIRED;
        }
        return WeatherPhase.fromProgress((double) dt / (double) lifetimeTicks);
    }

    public boolean isExpired(long gameTick) {
        return phaseAt(gameTick) == WeatherPhase.EXPIRED;
    }

    /**
     * Evaluates local bow-front intensity and anomaly factor in O(1) double-precision math.
     */
    public LocalEvaluation evaluateAt(double x, double z, long gameTick) {
        WeatherPhase phase = phaseAt(gameTick);
        if (phase == WeatherPhase.EXPIRED) {
            return new LocalEvaluation(this, WeatherPhase.EXPIRED, 0.0, 0.0, false, Double.POSITIVE_INFINITY, 0.0, 0.0);
        }

        Center c = centerAt(gameTick);
        double dx = x - c.x();
        double dz = z - c.z();
        double dist = Math.hypot(dx, dz);
        double dirX = dist > 1e-4 ? -dx / dist : 0.0;
        double dirZ = dist > 1e-4 ? -dz / dist : 0.0;

        // Rotate into storm-local axes so squall lines travel perpendicular to heading.
        double cos = Math.cos(headingAngle);
        double sin = Math.sin(headingAngle);
        double along = dx * cos + dz * sin;
        double cross = -dx * sin + dz * cos;

        // Subtle seeded parabolic bow-front warp mimicking real Midwest bow-echo supercells.
        double span = coreRadius * ellipseRatio;
        double crossNorm = Math.max(-1.25, Math.min(1.25, cross / span));
        double bowSign = (seed & 1L) == 0L ? 1.0 : -1.0;
        double bowStrength = (weatherId == WeatherId.SUPERCELL_TEMPEST || weatherId == WeatherId.SANDSTORM_HABOOB) ? 0.22 : 0.10;
        along -= bowSign * coreRadius * bowStrength * (crossNorm * crossNorm);

        double normDist = Math.hypot(along / coreRadius, cross / span);
        double falloffRatio = falloffRadius / coreRadius;

        double spatialWeight;
        if (normDist <= 1.0) {
            spatialWeight = 1.0;
        } else if (normDist >= falloffRatio) {
            spatialWeight = 0.0;
        } else {
            double t = (normDist - 1.0) / Math.max(0.01, falloffRatio - 1.0);
            spatialWeight = 1.0 - smoothstep(t);
        }

        boolean inEye = false;
        if (hasEye && normDist < eyeRatio) {
            inEye = true;
            double eyeT = normDist / Math.max(0.01, eyeRatio);
            spatialWeight *= (0.08 + 0.92 * smoothstep(eyeT));
        }

        double progress = progressAt(gameTick);
        double lifeIntensity = WeatherPhase.rawIntensityCurve(progress) * baseIntensity;
        double fastClearScalar = 1.0;
        if (fastClearStartTick >= 0L) {
            double fadeT = WeatherPhase.clamp01((double) Math.max(0L, gameTick - fastClearStartTick) / (double) FAST_CLEAR_DURATION_TICKS);
            fastClearScalar = 1.0 - smoothstep(fadeT);
        }

        double finalIntensity = WeatherPhase.clamp01(lifeIntensity * spatialWeight * fastClearScalar);
        double rawAnomaly = anomalyOverride >= 0.0
                ? WeatherPhase.clamp01(anomalyOverride)
                : WeatherPhase.rawAnomalyCurve(progress) * weatherId.anomalyPeakCap();
        double finalAnomaly = WeatherPhase.clamp01(rawAnomaly * spatialWeight * fastClearScalar);

        return new LocalEvaluation(this, phase, finalIntensity, finalAnomaly, inEye, dist, dirX, dirZ);
    }

    public StormCore withPhaseOverride(WeatherPhase phase, long gameTick) {
        return new StormCore(
                coreId, weatherId, seed, signatureMoment,
                originX, originZ, velX, velZ, birthTick, lifetimeTicks,
                coreRadius, falloffRadius, headingAngle, ellipseRatio,
                hasEye, eyeRatio, phase.ordinal(), anomalyOverride,
                frozen, frozen ? gameTick : frozenTick, baseIntensity, -1L
        );
    }

    public StormCore withAutoPhase() {
        return new StormCore(
                coreId, weatherId, seed, signatureMoment,
                originX, originZ, velX, velZ, birthTick, lifetimeTicks,
                coreRadius, falloffRadius, headingAngle, ellipseRatio,
                hasEye, eyeRatio, -1, anomalyOverride,
                frozen, frozenTick, baseIntensity, fastClearStartTick
        );
    }

    public StormCore withAnomalyOverride(double override) {
        double clamped = override < 0.0 ? -1.0 : WeatherPhase.clamp01(override);
        return new StormCore(
                coreId, weatherId, seed, signatureMoment,
                originX, originZ, velX, velZ, birthTick, lifetimeTicks,
                coreRadius, falloffRadius, headingAngle, ellipseRatio,
                hasEye, eyeRatio, phaseOverrideOrdinal, clamped,
                frozen, frozenTick, baseIntensity, fastClearStartTick
        );
    }

    public StormCore withFrozen(boolean shouldFreeze, long gameTick) {
        if (shouldFreeze == frozen) return this;
        if (shouldFreeze) {
            return new StormCore(
                    coreId, weatherId, seed, signatureMoment,
                    originX, originZ, velX, velZ, birthTick, lifetimeTicks,
                    coreRadius, falloffRadius, headingAngle, ellipseRatio,
                    hasEye, eyeRatio, phaseOverrideOrdinal, anomalyOverride,
                    true, gameTick, baseIntensity, fastClearStartTick
            );
        }
        // Shift birthTick forward by frozen duration so unfreezing never snaps the storm wall forward!
        long pausedDelta = Math.max(0L, gameTick - frozenTick);
        return new StormCore(
                coreId, weatherId, seed, signatureMoment,
                originX, originZ, velX, velZ, birthTick + pausedDelta, lifetimeTicks,
                coreRadius, falloffRadius, headingAngle, ellipseRatio,
                hasEye, eyeRatio, phaseOverrideOrdinal, anomalyOverride,
                false, gameTick, baseIntensity, fastClearStartTick
        );
    }

    public StormCore withSignatureMoment(boolean enabled) {
        return new StormCore(
                coreId, weatherId, seed, enabled,
                originX, originZ, velX, velZ, birthTick, lifetimeTicks,
                coreRadius, falloffRadius, headingAngle, ellipseRatio,
                hasEye || (enabled && weatherId.supportsEye()), eyeRatio,
                phaseOverrideOrdinal, anomalyOverride,
                frozen, frozenTick, baseIntensity, fastClearStartTick
        );
    }

    public StormCore withFastClear(long gameTick) {
        if (fastClearStartTick >= 0L) return this;
        return new StormCore(
                coreId, weatherId, seed, signatureMoment,
                originX, originZ, velX, velZ, birthTick, lifetimeTicks,
                coreRadius, falloffRadius, headingAngle, ellipseRatio,
                hasEye, eyeRatio, phaseOverrideOrdinal, anomalyOverride,
                false, gameTick, baseIntensity, gameTick
        );
    }

    private static double smoothstep(double t) {
        double x = WeatherPhase.clamp01(t);
        return x * x * (3.0 - 2.0 * x);
    }
}
