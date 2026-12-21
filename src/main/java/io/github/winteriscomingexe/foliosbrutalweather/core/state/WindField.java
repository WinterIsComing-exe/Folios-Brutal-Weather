package io.github.winteriscomingexe.foliosbrutalweather.core.state;

/**
 * Shared deterministic wind vector math used identically by server and client.
 */
public final class WindField {
    public record WindVector(double x, double z) {
        public double speed() {
            return Math.hypot(x, z);
        }
    }

    private WindField() {
    }

    public static WindVector sample(StormCore core, double y, long gameTick, double localIntensity, boolean inEye) {
        if (core == null || localIntensity <= 0.01) {
            double gentleAngle = (gameTick * 0.00018) % (Math.PI * 2.0);
            return new WindVector(Math.cos(gentleAngle) * 0.14, Math.sin(gentleAngle) * 0.14);
        }

        double speedBase = switch (core.weatherId()) {
            case CLEAR -> 0.18;
            case HEAVY_DOWNPOUR -> 0.45;
            case ACID_SQUALL -> 0.55;
            case ASHFALL_EMBER -> 0.50;
            case ION_STORM -> 0.72;
            case HAILSTORM -> 0.78;
            case WHITEOUT_BLIZZARD -> 0.92;
            case SUPERCELL_TEMPEST -> 1.05;
            case SANDSTORM_HABOOB -> 1.15;
        };

        double effTick = core.effectiveTick(gameTick);
        double gust = 1.0 + 0.25 * Math.sin(effTick * 0.031 + core.seed() * 0.01)
                + 0.12 * Math.sin(effTick * 0.089 + core.seed() * 0.07);
        double heightScale = Math.max(0.75, Math.min(1.45, 0.85 + (y - 64.0) * 0.003));
        double eyeScale = inEye ? 0.18 : 1.0;

        double magnitude = speedBase * localIntensity * gust * heightScale * eyeScale;
        double dirAngle = core.headingAngle() + 0.14 * Math.sin(effTick * 0.011 + core.seed() * 0.03);
        return new WindVector(Math.cos(dirAngle) * magnitude, Math.sin(dirAngle) * magnitude);
    }
}
