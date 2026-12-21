package io.github.winteriscomingexe.foliosbrutalweather.core.state;

import io.github.winteriscomingexe.foliosbrutalweather.core.definition.BiomeCategory;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherCatalog;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Per-dimension weather simulation state (pure Java, zero Minecraft/NeoForge imports).
 */
public final class DimensionWeatherState {
    private long activeAccumulatedTicks;
    private long calmWindowRemainingTicks;
    private int currentTier;
    private int stormsSinceLastRelief;
    private long nextCoreId = 1L;
    private long nextNaturalSpawnActiveTick = 2400L;
    private long rngSeed;
    private boolean lastVanillaMirrorRain;
    private boolean lastVanillaMirrorThunder;
    private boolean dirty;
    private boolean forceNextSignature;

    private final List<StormCore> activeCores = new ArrayList<>();
    private final ForecastQueue forecastQueue = new ForecastQueue();

    public DimensionWeatherState(long initialSeed) {
        this.rngSeed = initialSeed == 0L ? 0x5F3759DF1234L : initialSeed;
    }

    public long getActiveAccumulatedTicks() { return activeAccumulatedTicks; }
    public long getCalmWindowRemainingTicks() { return calmWindowRemainingTicks; }
    public int getCurrentTier() { return currentTier; }
    public int getStormsSinceLastRelief() { return stormsSinceLastRelief; }
    public long getNextCoreId() { return nextCoreId; }
    public long getNextNaturalSpawnActiveTick() { return nextNaturalSpawnActiveTick; }
    public long getRngSeed() { return rngSeed; }
    public boolean getLastVanillaMirrorRain() { return lastVanillaMirrorRain; }
    public boolean getLastVanillaMirrorThunder() { return lastVanillaMirrorThunder; }
    public boolean isForceNextSignature() { return forceNextSignature; }
    public List<StormCore> getActiveCores() { return Collections.unmodifiableList(activeCores); }
    public ForecastQueue getForecastQueue() { return forecastQueue; }

    public boolean consumeDirty() {
        boolean was = dirty;
        dirty = false;
        return was;
    }

    public void markDirty() {
        this.dirty = true;
    }

    public void restore(
            long activeAccumulatedTicks,
            long calmWindowRemainingTicks,
            int currentTier,
            int stormsSinceLastRelief,
            long nextCoreId,
            long nextNaturalSpawnActiveTick,
            long rngSeed,
            boolean lastRain,
            boolean lastThunder,
            List<StormCore> cores,
            List<WeatherId> forecast
    ) {
        this.activeAccumulatedTicks = Math.max(0L, activeAccumulatedTicks);
        this.calmWindowRemainingTicks = Math.max(0L, calmWindowRemainingTicks);
        this.currentTier = Math.max(0, Math.min(3, currentTier));
        this.stormsSinceLastRelief = Math.max(0, stormsSinceLastRelief);
        this.nextCoreId = Math.max(1L, nextCoreId);
        this.nextNaturalSpawnActiveTick = Math.max(0L, nextNaturalSpawnActiveTick);
        this.rngSeed = rngSeed == 0L ? 0x5F3759DF1234L : rngSeed;
        this.lastVanillaMirrorRain = lastRain;
        this.lastVanillaMirrorThunder = lastThunder;
        this.activeCores.clear();
        this.activeCores.addAll(cores);
        this.forecastQueue.replaceAll(forecast);
        this.dirty = false;
    }

    public void setVanillaMirror(boolean rain, boolean thunder) {
        if (this.lastVanillaMirrorRain != rain || this.lastVanillaMirrorThunder != thunder) {
            this.lastVanillaMirrorRain = rain;
            this.lastVanillaMirrorThunder = thunder;
            this.dirty = true;
        }
    }

    public void setForceNextSignature(boolean enabled) {
        this.forceNextSignature = enabled;
    }

    public void setNextNaturalSpawnActiveTick(long tick) {
        this.nextNaturalSpawnActiveTick = Math.max(0L, tick);
        this.dirty = true;
    }

    public void setActiveAccumulatedTicks(long ticks) {
        this.activeAccumulatedTicks = Math.max(0L, ticks);
        this.dirty = true;
    }

    public void setCalmWindowRemainingTicks(long ticks) {
        this.calmWindowRemainingTicks = Math.max(0L, ticks);
        this.dirty = true;
    }

    public void resetProgression() {
        this.activeAccumulatedTicks = 0L;
        this.calmWindowRemainingTicks = 0L;
        this.nextNaturalSpawnActiveTick = 2400L;
        this.stormsSinceLastRelief = 0;
        this.currentTier = 0;
        this.forecastQueue.clear();
        this.dirty = true;
    }

    public boolean advanceClock(int starterGraceDays, EscalationModel.Mode mode, int lockedTier) {
        this.activeAccumulatedTicks++;
        if (this.calmWindowRemainingTicks > 0L) {
            this.calmWindowRemainingTicks--;
        }
        int newTier = EscalationModel.computeTier(activeAccumulatedTicks, starterGraceDays, mode, lockedTier);
        if (newTier != this.currentTier) {
            this.currentTier = newTier;
            this.dirty = true;
            return true;
        }
        return false;
    }

    public boolean pruneExpiredCores(long gameTick) {
        boolean removed = activeCores.removeIf(core -> core.isExpired(gameTick));
        if (removed) {
            dirty = true;
        }
        return removed;
    }

    public StormCore spawnCoreUpwind(
            WeatherId weatherId,
            double anchorX,
            double anchorZ,
            double distance,
            double headingAngle,
            long gameTick,
            WeatherPhase optionalStartPhase
    ) {
        Random rng = nextRandom();
        long id = nextCoreId++;
        long seed = rng.nextLong();
        boolean signature = forceNextSignature || rng.nextDouble() < weatherId.signatureChance();
        forceNextSignature = false;

        long span = Math.max(0L, weatherId.maxDurationTicks() - weatherId.minDurationTicks());
        long lifetime = weatherId.minDurationTicks() + (span > 0L ? Math.abs(rng.nextLong()) % (span + 1L) : 0L);

        double speed = distance > 5.0
                ? Math.max(0.06, Math.min(0.32, distance / Math.max(600.0, lifetime * 0.52)))
                : Math.min(0.08, weatherId.defaultSpeedBlocksPerTick() * 0.12);
        double spawnX = anchorX - Math.cos(headingAngle) * distance;
        double spawnZ = anchorZ - Math.sin(headingAngle) * distance;
        double velX = Math.cos(headingAngle) * speed;
        double velZ = Math.sin(headingAngle) * speed;

        boolean hasEye = weatherId.supportsEye() && (signature || rng.nextDouble() < 0.25);
        long birthTick = gameTick;
        int phaseOverride = optionalStartPhase != null ? optionalStartPhase.ordinal() : -1;
        if (optionalStartPhase != null && distance <= 5.0) {
            birthTick = gameTick - (long) (lifetime * optionalStartPhase.midpointProgress());
            phaseOverride = -1;
        }

        StormCore core = new StormCore(
                id,
                weatherId,
                seed,
                signature,
                spawnX,
                spawnZ,
                velX,
                velZ,
                birthTick,
                lifetime,
                weatherId.defaultCoreRadius() * (0.9 + rng.nextDouble() * 0.25),
                weatherId.defaultFalloffRadius() * (0.9 + rng.nextDouble() * 0.25),
                headingAngle,
                weatherId.defaultEllipseRatio(),
                hasEye,
                0.24,
                phaseOverride,
                -1.0,
                false,
                gameTick,
                0.88 + rng.nextDouble() * 0.12,
                -1L
        );
        activeCores.add(core);
        dirty = true;
        return core;
    }

    public WeatherId rollNextForecast(BiomeCategory biome, int reliefThreshold) {
        Random rng = nextRandom();
        boolean inCalm = calmWindowRemainingTicks > 0L;
        WeatherId picked = forecastQueue.pollNext(rng, currentTier, inCalm, biome);
        if (!inCalm && picked.isBrutal()) {
            stormsSinceLastRelief++;
            if (EscalationModel.shouldEnterCalmRelief(stormsSinceLastRelief, reliefThreshold)) {
                stormsSinceLastRelief = 0;
                calmWindowRemainingTicks = EscalationModel.calmReliefDurationTicks(currentTier);
            }
        }
        dirty = true;
        return picked;
    }

    public void addOrReplaceCore(StormCore core) {
        for (int i = 0; i < activeCores.size(); i++) {
            if (activeCores.get(i).coreId() == core.coreId()) {
                activeCores.set(i, core);
                dirty = true;
                return;
            }
        }
        activeCores.add(core);
        dirty = true;
    }

    public boolean replaceNearestCore(double x, double z, long gameTick, StormCore replacement) {
        int idx = findNearestCoreIndex(x, z, gameTick);
        if (idx < 0) return false;
        activeCores.set(idx, replacement);
        dirty = true;
        return true;
    }

    public StormCore findNearestCore(double x, double z, long gameTick) {
        int idx = findNearestCoreIndex(x, z, gameTick);
        return idx >= 0 ? activeCores.get(idx) : null;
    }

    private int findNearestCoreIndex(double x, double z, long gameTick) {
        int bestIdx = -1;
        double bestDist = Double.POSITIVE_INFINITY;
        for (int i = 0; i < activeCores.size(); i++) {
            StormCore c = activeCores.get(i);
            StormCore.Center center = c.centerAt(gameTick);
            double d = Math.hypot(x - center.x(), z - center.z());
            if (d < bestDist) {
                bestDist = d;
                bestIdx = i;
            }
        }
        return bestIdx;
    }

    public void clearAll(boolean smooth, long gameTick) {
        if (!smooth) {
            if (!activeCores.isEmpty()) {
                activeCores.clear();
                dirty = true;
            }
            return;
        }
        for (int i = 0; i < activeCores.size(); i++) {
            activeCores.set(i, activeCores.get(i).withFastClear(gameTick));
        }
        if (!activeCores.isEmpty()) {
            dirty = true;
        }
    }

    public static CoreSample evaluateFromCores(
            List<StormCore> cores,
            double x,
            double y,
            double z,
            long gameTick,
            BiomeCategory localBiome
    ) {
        if (cores == null || cores.isEmpty()) {
            return CoreSample.CLEAR_CALM;
        }

        StormCore.LocalEvaluation first = null;
        StormCore.LocalEvaluation second = null;
        for (StormCore core : cores) {
            StormCore.LocalEvaluation eval = core.evaluateAt(x, z, gameTick);
            if (eval.phase() == WeatherPhase.EXPIRED || eval.intensity() <= 0.01) {
                continue;
            }
            if (first == null || eval.intensity() > first.intensity()) {
                second = first;
                first = eval;
            } else if (second == null || eval.intensity() > second.intensity()) {
                second = eval;
            }
        }

        if (first == null) {
            return CoreSample.CLEAR_CALM;
        }

        WeatherId firstLocal = WeatherCatalog.manifestForBiome(first.core().weatherId(), localBiome);
        WeatherId secondLocal = second != null ? WeatherCatalog.manifestForBiome(second.core().weatherId(), localBiome) : null;
        WeatherCatalog.OverlapResult overlap = WeatherCatalog.resolveOverlap(
                firstLocal, first.intensity(),
                secondLocal, second != null ? second.intensity() : 0.0
        );

        WindField.WindVector wind = WindField.sample(first.core(), y, gameTick, first.intensity(), first.inEye());
        return new CoreSample(
                first.core().coreId(),
                overlap.resolvedDominant(),
                overlap.secondary(),
                overlap.synergyId(),
                first.phase(),
                first.intensity(),
                first.anomalyFactor(),
                wind.x(),
                wind.z(),
                first.inEye(),
                first.distToCenter(),
                first.dirToCenterX(),
                first.dirToCenterZ(),
                first.core().signatureMoment()
        );
    }

    public Random nextRandom() {
        // Advance deterministic LCG seed so forecasts remain reproducible across reloads.
        rngSeed = rngSeed * 6364136223846793005L + 1442695040888963407L;
        return new Random(rngSeed);
    }
}
