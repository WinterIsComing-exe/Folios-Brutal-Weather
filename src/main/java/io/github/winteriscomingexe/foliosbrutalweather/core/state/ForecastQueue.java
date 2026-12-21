package io.github.winteriscomingexe.foliosbrutalweather.core.state;

import io.github.winteriscomingexe.foliosbrutalweather.core.definition.BiomeCategory;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherCatalog;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Pre-rolled lookahead weather queue (prevents relog RNG cheese and powers future Barometer items).
 */
public final class ForecastQueue {
    public static final int TARGET_SIZE = 3;
    private final List<WeatherId> upcoming = new ArrayList<>(TARGET_SIZE);

    public List<WeatherId> view() {
        return Collections.unmodifiableList(upcoming);
    }

    public void replaceAll(List<WeatherId> entries) {
        upcoming.clear();
        for (WeatherId id : entries) {
            if (id != null && upcoming.size() < TARGET_SIZE) {
                upcoming.add(id);
            }
        }
    }

    public void clear() {
        upcoming.clear();
    }

    public void ensureFilled(Random rng, int tier, boolean inCalmWindow, BiomeCategory biome) {
        while (upcoming.size() < TARGET_SIZE) {
            upcoming.add(rollNext(rng, tier, inCalmWindow, biome, upcoming.isEmpty() ? null : upcoming.get(upcoming.size() - 1)));
        }
    }

    public WeatherId pollNext(Random rng, int tier, boolean inCalmWindow, BiomeCategory biome) {
        ensureFilled(rng, tier, inCalmWindow, biome);
        WeatherId next = upcoming.remove(0);
        ensureFilled(rng, tier, inCalmWindow, biome);
        return next;
    }

    private static WeatherId rollNext(Random rng, int tier, boolean inCalmWindow, BiomeCategory biome, WeatherId previous) {
        if (inCalmWindow) {
            return rng.nextDouble() < 0.78 ? WeatherId.CLEAR : WeatherId.HEAVY_DOWNPOUR;
        }
        int totalWeight = 0;
        WeatherId[] all = WeatherId.values();
        int[] weights = new int[all.length];
        for (int i = 0; i < all.length; i++) {
            WeatherId candidate = all[i];
            if (candidate.minTier() > tier) {
                weights[i] = 0;
                continue;
            }
            int w = WeatherCatalog.weightForBiome(candidate, biome);
            // Reduce immediate identical back-to-back brutal storm fatigue.
            if (candidate == previous && candidate.isBrutal()) {
                w = Math.max(1, w / 4);
            }
            weights[i] = Math.max(0, w);
            totalWeight += weights[i];
        }
        if (totalWeight <= 0) {
            return WeatherId.CLEAR;
        }
        int pick = rng.nextInt(totalWeight);
        int running = 0;
        for (int i = 0; i < all.length; i++) {
            running += weights[i];
            if (pick < running) {
                return all[i];
            }
        }
        return WeatherId.CLEAR;
    }
}
