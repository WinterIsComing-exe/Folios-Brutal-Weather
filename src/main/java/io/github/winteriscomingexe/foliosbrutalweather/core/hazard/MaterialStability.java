package io.github.winteriscomingexe.foliosbrutalweather.core.hazard;

/**
 * Pure 0.0-1.0 structural resistance rules and fairness math (Law 1 & Law 5).
 * Decoupled from Minecraft block IDs so unit tests run headless in ~2 seconds.
 */
public final class MaterialStability {
    public static final double THIN_GLASS_PANE = 0.15;
    public static final double CROP_OR_FLOWER = 0.25;
    public static final double LEAVES_FOLIAGE = 0.30;
    public static final double WOOD_OR_PLANK = 0.45;
    public static final double SOLID_OR_TINTED_GLASS = 0.78;
    public static final double STONE_OR_BRICK = 0.95;
    public static final double METAL_OR_OBSIDIAN = 1.00;

    public static final double ARMOR_SAFE_FLOOR_FRACTION = 0.05;

    private MaterialStability() {
    }

    public static boolean canHailShatter(double stability) {
        return stability < 0.35;
    }

    /**
     * Acid corrosion never silently shatters worn armor below the 5% safety floor.
     */
    public static boolean canCorrodeArmorSafely(int currentDamage, int maxDamage) {
        if (maxDamage <= 0) return false;
        int remaining = maxDamage - currentDamage;
        int floor = Math.max(1, (int) Math.ceil(maxDamage * ARMOR_SAFE_FLOOR_FRACTION));
        return remaining > floor;
    }

    /**
     * Overhead shield defense requires blocking while actually pitching gaze upward.
     */
    public static boolean isBlockingOverheadHail(boolean isBlocking, float pitchDegrees) {
        return isBlocking && pitchDegrees <= -25.0f;
    }

    /**
     * Deterministic wind bracing reduction shared identically by server and client.
     */
    public static double windBraceScale(boolean sneaking, boolean climbing, boolean bracingShieldIntoWind) {
        if (climbing) return 0.0;
        double scale = 1.0;
        if (sneaking) scale *= 0.35;
        if (bracingShieldIntoWind) scale *= 0.25;
        return scale;
    }

    /**
     * Synchronized 96-tick Hailstorm volley rhythm:
     * 0..37 = active barrage, 38..81 = suspended hush (0 damage!), 82..95 = crashing impact wave.
     */
    public static boolean isHailDamageTick(long gameTick, boolean anomalyActive) {
        if (!anomalyActive) return (gameTick % 12L) == 0L;
        long cycle = Math.floorMod(gameTick, 96L);
        if (cycle >= 38L && cycle <= 81L) return false;
        if (cycle >= 82L) return (cycle % 4L) == 0L;
        return (cycle % 10L) == 0L;
    }

    public static boolean isHailSuspendedPhase(long gameTick, boolean anomalyActive) {
        if (!anomalyActive) return false;
        long cycle = Math.floorMod(gameTick, 96L);
        return cycle >= 38L && cycle <= 81L;
    }
}
