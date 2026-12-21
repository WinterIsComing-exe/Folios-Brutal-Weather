package io.github.winteriscomingexe.foliosbrutalweather.api;

import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.StormCore;

import java.util.List;

/**
 * Public immutable snapshot exposed to the client mirror, HUD, and future mod integrations.
 */
public record WeatherSnapshot(
        long serverTick,
        long activeAccumulatedTicks,
        int currentTier,
        boolean inStarterGrace,
        long calmWindowRemainingTicks,
        List<StormCore> activeCores,
        List<WeatherId> forecast
) {
    public WeatherSnapshot {
        activeCores = List.copyOf(activeCores);
        forecast = List.copyOf(forecast);
    }
}
