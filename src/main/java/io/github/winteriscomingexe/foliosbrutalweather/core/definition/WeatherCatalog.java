package io.github.winteriscomingexe.foliosbrutalweather.core.definition;

/**
 * Pure biome eligibility, local manifestation mapping, and overlap synergy resolution.
 */
public final class WeatherCatalog {
    public static final String SYNERGY_NONE = "none";
    public static final String SYNERGY_CORROSIVE_TEMPEST = "corrosive_tempest";
    public static final String SYNERGY_AURORA_FRACTURE = "aurora_fracture";
    public static final String SYNERGY_DRY_LIGHTNING_HABOOB = "dry_lightning_haboob";
    public static final String SYNERGY_RAIN_CANCELS_ASH = "rain_cancels_ash";

    public record OverlapResult(WeatherId resolvedDominant, WeatherId secondary, String synergyId, boolean cancelsSecondaryHazard) {
    }

    private WeatherCatalog() {
    }

    /**
     * Resolves how a macro storm front manifests locally inside the player's biome category.
     */
    public static WeatherId manifestForBiome(WeatherId front, BiomeCategory biome) {
        if (front == WeatherId.HEAVY_DOWNPOUR) {
            return switch (biome) {
                case COLD_SNOWY -> WeatherId.WHITEOUT_BLIZZARD;
                case ARID -> WeatherId.SANDSTORM_HABOOB;
                default -> WeatherId.HEAVY_DOWNPOUR;
            };
        }
        if (front == WeatherId.WHITEOUT_BLIZZARD && biome == BiomeCategory.ARID) {
            return WeatherId.SANDSTORM_HABOOB;
        }
        return front;
    }

    public static int weightForBiome(WeatherId id, BiomeCategory biome) {
        int base = id.baseWeight();
        return switch (id) {
            case WHITEOUT_BLIZZARD -> biome == BiomeCategory.COLD_SNOWY ? base * 2 : (biome == BiomeCategory.ARID ? 0 : Math.max(1, base / 3));
            case SANDSTORM_HABOOB -> biome == BiomeCategory.ARID ? base * 2 : (biome == BiomeCategory.COLD_SNOWY ? 0 : Math.max(1, base / 4));
            case ASHFALL_EMBER -> biome == BiomeCategory.VOLCANIC_WARM ? base * 2 : base;
            case ACID_SQUALL -> biome == BiomeCategory.WET_LUSH || biome == BiomeCategory.VOLCANIC_WARM ? (int) (base * 1.4) : base;
            default -> base;
        };
    }

    /**
     * Deterministic overlap rules from Chapter 1 preventing grey-sludge skies and double damage.
     */
    public static OverlapResult resolveOverlap(WeatherId a, double intensityA, WeatherId b, double intensityB) {
        if (b == null || intensityB <= 0.05 || a == b) {
            return new OverlapResult(a, null, SYNERGY_NONE, false);
        }

        // Physical cancel: water beats fire/embers unconditionally (Law 1).
        if ((a == WeatherId.HEAVY_DOWNPOUR && b == WeatherId.ASHFALL_EMBER)
                || (a == WeatherId.ASHFALL_EMBER && b == WeatherId.HEAVY_DOWNPOUR)) {
            return new OverlapResult(WeatherId.HEAVY_DOWNPOUR, WeatherId.ASHFALL_EMBER, SYNERGY_RAIN_CANCELS_ASH, true);
        }

        if (pairMatches(a, b, WeatherId.ACID_SQUALL, WeatherId.SUPERCELL_TEMPEST)) {
            WeatherId dom = intensityA >= intensityB ? a : b;
            WeatherId sec = dom == a ? b : a;
            return new OverlapResult(dom, sec, SYNERGY_CORROSIVE_TEMPEST, false);
        }

        if (pairMatches(a, b, WeatherId.WHITEOUT_BLIZZARD, WeatherId.ION_STORM)) {
            WeatherId dom = intensityA >= intensityB ? a : b;
            WeatherId sec = dom == a ? b : a;
            return new OverlapResult(dom, sec, SYNERGY_AURORA_FRACTURE, false);
        }

        if (pairMatches(a, b, WeatherId.SANDSTORM_HABOOB, WeatherId.SUPERCELL_TEMPEST)) {
            WeatherId dom = intensityA >= intensityB ? a : b;
            WeatherId sec = dom == a ? b : a;
            return new OverlapResult(dom, sec, SYNERGY_DRY_LIGHTNING_HABOOB, false);
        }

        // Default dominant arbitration: weighted intensity, tie-broken by priorityRank.
        boolean aWins = Math.abs(intensityA - intensityB) > 0.02
                ? intensityA > intensityB
                : a.priorityRank() >= b.priorityRank();
        return aWins
                ? new OverlapResult(a, b, SYNERGY_NONE, false)
                : new OverlapResult(b, a, SYNERGY_NONE, false);
    }

    private static boolean pairMatches(WeatherId a, WeatherId b, WeatherId target1, WeatherId target2) {
        return (a == target1 && b == target2) || (a == target2 && b == target1);
    }
}
