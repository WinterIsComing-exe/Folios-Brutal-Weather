package io.github.winteriscomingexe.foliosbrutalweather.core.definition;

import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Canonical v1.0 weather roster (4 vanilla overhauls + 5 signature brutal weathers).
 * Pure enum safe for unit tests, persistence, and future cross-loader extraction.
 */
public enum WeatherId {
    CLEAR(
            "clear", false, false, false, false,
            7200L, 16800L, 260.0, 520.0, 0.35, 1.4,
            0, 18, 0, false, 0.05, 0.0
    ),
    HEAVY_DOWNPOUR(
            "heavy_downpour", false, false, true, false,
            6000L, 12000L, 260.0, 520.0, 0.65, 1.6,
            0, 22, 10, false, 0.35, 0.25
    ),
    SUPERCELL_TEMPEST(
            "supercell_tempest", true, true, true, true,
            5400L, 9000L, 220.0, 460.0, 0.90, 2.0,
            0, 16, 40, false, 1.00, 0.08
    ),
    WHITEOUT_BLIZZARD(
            "whiteout_blizzard", true, true, true, false,
            5400L, 8400L, 230.0, 460.0, 0.85, 1.7,
            1, 14, 35, false, 0.95, 0.06
    ),
    HAILSTORM(
            "hailstorm", true, true, true, false,
            3000L, 4800L, 170.0, 340.0, 0.95, 1.5,
            1, 11, 50, false, 0.90, 0.07
    ),
    SANDSTORM_HABOOB(
            "sandstorm_haboob", true, true, false, false,
            4800L, 7800L, 210.0, 420.0, 1.05, 2.2,
            1, 13, 45, true, 0.88, 0.08
    ),
    ACID_SQUALL(
            "acid_squall", true, true, true, false,
            4200L, 6600L, 190.0, 390.0, 0.72, 1.6,
            2, 10, 60, false, 0.95, 0.06
    ),
    ASHFALL_EMBER(
            "ashfall_ember", true, true, false, false,
            4800L, 7800L, 200.0, 420.0, 0.68, 1.8,
            2, 9, 55, false, 0.92, 0.06
    ),
    ION_STORM(
            "ion_storm", true, true, false, true,
            4800L, 7200L, 230.0, 470.0, 0.80, 1.9,
            3, 6, 80, false, 1.00, 0.05
    );

    private static final Map<String, WeatherId> BY_ID = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(WeatherId::id, Function.identity()));

    private final String id;
    private final boolean brutal;
    private final boolean blocksSleepAtPeak;
    private final boolean mirrorsVanillaRain;
    private final boolean mirrorsVanillaThunder;
    private final long minDurationTicks;
    private final long maxDurationTicks;
    private final double defaultCoreRadius;
    private final double defaultFalloffRadius;
    private final double defaultSpeedBlocksPerTick;
    private final double defaultEllipseRatio;
    private final int minTier;
    private final int baseWeight;
    private final int priorityRank;
    private final boolean supportsEye;
    private final double anomalyPeakCap;
    private final double signatureChance;

    WeatherId(
            String id,
            boolean brutal,
            boolean blocksSleepAtPeak,
            boolean mirrorsVanillaRain,
            boolean mirrorsVanillaThunder,
            long minDurationTicks,
            long maxDurationTicks,
            double defaultCoreRadius,
            double defaultFalloffRadius,
            double defaultSpeedBlocksPerTick,
            double defaultEllipseRatio,
            int minTier,
            int baseWeight,
            int priorityRank,
            boolean supportsEye,
            double anomalyPeakCap,
            double signatureChance
    ) {
        this.id = id;
        this.brutal = brutal;
        this.blocksSleepAtPeak = blocksSleepAtPeak;
        this.mirrorsVanillaRain = mirrorsVanillaRain;
        this.mirrorsVanillaThunder = mirrorsVanillaThunder;
        this.minDurationTicks = minDurationTicks;
        this.maxDurationTicks = maxDurationTicks;
        this.defaultCoreRadius = defaultCoreRadius;
        this.defaultFalloffRadius = defaultFalloffRadius;
        this.defaultSpeedBlocksPerTick = defaultSpeedBlocksPerTick;
        this.defaultEllipseRatio = defaultEllipseRatio;
        this.minTier = minTier;
        this.baseWeight = baseWeight;
        this.priorityRank = priorityRank;
        this.supportsEye = supportsEye;
        this.anomalyPeakCap = anomalyPeakCap;
        this.signatureChance = signatureChance;
    }

    public String id() { return id; }
    public boolean isBrutal() { return brutal; }
    public boolean blocksSleepAtPeak() { return blocksSleepAtPeak; }
    public boolean mirrorsVanillaRain() { return mirrorsVanillaRain; }
    public boolean mirrorsVanillaThunder() { return mirrorsVanillaThunder; }
    public long minDurationTicks() { return minDurationTicks; }
    public long maxDurationTicks() { return maxDurationTicks; }
    public double defaultCoreRadius() { return defaultCoreRadius; }
    public double defaultFalloffRadius() { return defaultFalloffRadius; }
    public double defaultSpeedBlocksPerTick() { return defaultSpeedBlocksPerTick; }
    public double defaultEllipseRatio() { return defaultEllipseRatio; }
    public int minTier() { return minTier; }
    public int baseWeight() { return baseWeight; }
    public int priorityRank() { return priorityRank; }
    public boolean supportsEye() { return supportsEye; }
    public double anomalyPeakCap() { return anomalyPeakCap; }
    public double signatureChance() { return signatureChance; }

    public static Optional<WeatherId> fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase();
        int colon = normalized.indexOf(':');
        if (colon >= 0 && colon + 1 < normalized.length()) {
            normalized = normalized.substring(colon + 1);
        }
        return Optional.ofNullable(BY_ID.get(normalized));
    }
}
