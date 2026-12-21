package io.github.winteriscomingexe.foliosbrutalweather.core.state;

import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherCatalog;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;

/**
 * Immutable weather evaluation result at a specific (x, z, gameTick).
 */
public record CoreSample(
        long dominantCoreId,
        WeatherId dominantWeather,
        WeatherId secondaryWeather,
        String synergyId,
        WeatherPhase phase,
        double intensity,
        double anomalyFactor,
        double windX,
        double windZ,
        boolean inEye,
        double distToCoreCenter,
        double dirToCoreX,
        double dirToCoreZ,
        boolean signatureMoment
) {
    public static final CoreSample CLEAR_CALM = new CoreSample(
            -1L, WeatherId.CLEAR, null, WeatherCatalog.SYNERGY_NONE,
            WeatherPhase.BUILDUP, 0.0, 0.0,
            0.12, 0.04, false, Double.POSITIVE_INFINITY,
            0.0, 0.0, false
    );

    public boolean hasActiveStorm() {
        return dominantCoreId >= 0 && intensity > 0.01;
    }

    public boolean isViolentPeak() {
        return dominantWeather.blocksSleepAtPeak() && phase.isViolentPeak() && intensity >= 0.65 && !inEye;
    }
}
