package io.github.winteriscomingexe.foliosbrutalweather.core.state;

import java.util.Optional;

/**
 * The 4-stage Real-to-Surreal lifecycle arc (Trust -> Crack -> Rupture -> Scar).
 */
public enum WeatherPhase {
    OMEN("omen"),
    BUILDUP("buildup"),
    CRACK("crack"),
    RUPTURE("rupture"),
    CLEARING("clearing"),
    EXPIRED("expired");

    private final String id;

    WeatherPhase(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public boolean isViolentPeak() {
        return this == CRACK || this == RUPTURE;
    }

    public static WeatherPhase fromProgress(double progress) {
        if (progress < 0.12) return OMEN;
        if (progress < 0.34) return BUILDUP;
        if (progress < 0.48) return CRACK;
        if (progress < 0.76) return RUPTURE;
        if (progress < 1.00) return CLEARING;
        return EXPIRED;
    }

    public double midpointProgress() {
        return switch (this) {
            case OMEN -> 0.06;
            case BUILDUP -> 0.23;
            case CRACK -> 0.41;
            case RUPTURE -> 0.62;
            case CLEARING -> 0.88;
            case EXPIRED -> 1.00;
        };
    }

    public static double rawIntensityCurve(double progress) {
        double p = clamp01(progress);
        if (p < 0.12) return lerp(0.0, 0.18, p / 0.12);
        if (p < 0.34) return lerp(0.18, 0.72, (p - 0.12) / 0.22);
        if (p < 0.48) return lerp(0.72, 0.92, (p - 0.34) / 0.14);
        if (p < 0.62) return lerp(0.92, 1.00, (p - 0.48) / 0.14);
        if (p < 0.76) return lerp(1.00, 0.88, (p - 0.62) / 0.14);
        return lerp(0.88, 0.0, (p - 0.76) / 0.24);
    }

    public static double rawAnomalyCurve(double progress) {
        double p = clamp01(progress);
        if (p < 0.26) return 0.0;
        if (p < 0.34) return lerp(0.0, 0.25, (p - 0.26) / 0.08);
        if (p < 0.48) return lerp(0.25, 0.68, (p - 0.34) / 0.14);
        if (p < 0.62) return lerp(0.68, 1.00, (p - 0.48) / 0.14);
        if (p < 0.76) return lerp(1.00, 0.70, (p - 0.62) / 0.14);
        return lerp(0.70, 0.0, (p - 0.76) / 0.24);
    }

    public static Optional<WeatherPhase> fromId(String raw) {
        if (raw == null || raw.isBlank()) return Optional.empty();
        String norm = raw.trim().toLowerCase();
        for (WeatherPhase phase : values()) {
            if (phase.id.equals(norm)) return Optional.of(phase);
        }
        return Optional.empty();
    }

    public static double clamp01(double v) {
        if (Double.isNaN(v) || v <= 0.0) return 0.0;
        return Math.min(1.0, v);
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * clamp01(t);
    }
}
