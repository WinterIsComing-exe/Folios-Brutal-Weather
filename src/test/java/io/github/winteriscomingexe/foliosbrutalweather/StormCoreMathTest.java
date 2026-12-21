package io.github.winteriscomingexe.foliosbrutalweather;

import io.github.winteriscomingexe.foliosbrutalweather.core.definition.BiomeCategory;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherCatalog;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.CoreSample;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.DimensionWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.EscalationModel;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.ForecastQueue;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.StormCore;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.WeatherPhase;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StormCoreMathTest {
    @Test
    void farCoordinateEvaluationRemainsPrecise() {
        double farX = 25_000_000.0;
        double farZ = -18_500_000.0;
        StormCore core = new StormCore(
                1L, WeatherId.SUPERCELL_TEMPEST, 42L, false,
                farX, farZ, 1.0, 0.0,
                0L, 6000L, 220.0, 440.0, 0.0, 2.0,
                false, 0.24, WeatherPhase.RUPTURE.ordinal(), -1.0,
                false, 0L, 1.0, -1L
        );

        StormCore.LocalEvaluation inside = core.evaluateAt(farX + 50.0, farZ, 100L);
        StormCore.LocalEvaluation outside = core.evaluateAt(farX + 2000.0, farZ, 100L);
        assertTrue(inside.intensity() > 0.85);
        assertTrue(inside.anomalyFactor() > 0.75);
        assertEquals(0.0, outside.intensity(), 1e-9);
    }

    @Test
    void overlapRulesResolveSynergiesAndRainCancelsAsh() {
        var cancel = WeatherCatalog.resolveOverlap(WeatherId.ASHFALL_EMBER, 0.9, WeatherId.HEAVY_DOWNPOUR, 0.7);
        assertEquals(WeatherId.HEAVY_DOWNPOUR, cancel.resolvedDominant());
        assertEquals(WeatherCatalog.SYNERGY_RAIN_CANCELS_ASH, cancel.synergyId());
        assertTrue(cancel.cancelsSecondaryHazard());

        var corrosive = WeatherCatalog.resolveOverlap(WeatherId.ACID_SQUALL, 0.8, WeatherId.SUPERCELL_TEMPEST, 0.6);
        assertEquals(WeatherCatalog.SYNERGY_CORROSIVE_TEMPEST, corrosive.synergyId());
        assertFalse(corrosive.cancelsSecondaryHazard());
    }

    @Test
    void escalationTracksActiveTicksNotCalendarSkips() {
        assertEquals(0, EscalationModel.computeTier(0L, 2, EscalationModel.Mode.SAWTOOTH_WAVE, 0));
        assertTrue(EscalationModel.isInStarterGrace(24000L, 2, EscalationModel.Mode.SAWTOOTH_WAVE));
        assertFalse(EscalationModel.isInStarterGrace(48000L, 2, EscalationModel.Mode.SAWTOOTH_WAVE));
        assertEquals(1, EscalationModel.computeTier(48000L, 2, EscalationModel.Mode.SAWTOOTH_WAVE, 0));
        assertEquals(3, EscalationModel.computeTier(450000L, 2, EscalationModel.Mode.SAWTOOTH_WAVE, 0));
        assertEquals(2, EscalationModel.computeTier(10L, 2, EscalationModel.Mode.LOCKED_TIER, 2));
    }

    @Test
    void unknownWeatherIdsReturnEmptySafely() {
        assertTrue(WeatherId.fromId("foliosbrutalweather:future_meteor").isEmpty());
        assertEquals(WeatherId.ION_STORM, WeatherId.fromId("foliosbrutalweather:ion_storm").orElseThrow());
    }

    @Test
    void forecastQueueIsDeterministicAndRespectsTier() {
        ForecastQueue q1 = new ForecastQueue();
        ForecastQueue q2 = new ForecastQueue();
        q1.ensureFilled(new Random(99L), 0, false, BiomeCategory.TEMPERATE);
        q2.ensureFilled(new Random(99L), 0, false, BiomeCategory.TEMPERATE);
        assertEquals(q1.view(), q2.view());
        for (WeatherId id : q1.view()) {
            assertEquals(0, id.minTier());
        }
    }

    @Test
    void freezeShiftsBirthTickCleanlyWithoutTeleportingCore() {
        DimensionWeatherState state = new DimensionWeatherState(123L);
        StormCore core = state.spawnCoreUpwind(WeatherId.SANDSTORM_HABOOB, 0.0, 0.0, 0.0, 0.0, 100L, null);
        StormCore frozen = core.withFrozen(true, 500L);
        StormCore.Center cAtFreeze = frozen.centerAt(500L);
        StormCore.Center cLaterWhileFrozen = frozen.centerAt(1500L);
        assertEquals(cAtFreeze.x(), cLaterWhileFrozen.x(), 1e-6);

        StormCore resumed = frozen.withFrozen(false, 1500L);
        StormCore.Center cOnResume = resumed.centerAt(1500L);
        assertEquals(cAtFreeze.x(), cOnResume.x(), 1e-6);

        CoreSample sample = DimensionWeatherState.evaluateFromCores(List.of(resumed), 0.0, 64.0, 0.0, 1500L, BiomeCategory.ARID);
        assertTrue(sample.hasActiveStorm());
    }

    @Test
    void upwindStormArrivesNearTheAnchorAroundPeak() {
        DimensionWeatherState state = new DimensionWeatherState(777L);
        StormCore core = state.spawnCoreUpwind(
                WeatherId.SUPERCELL_TEMPEST, 0.0, 0.0, 680.0, 0.0, 0L, null
        );

        long peakTick = Math.round(core.lifetimeTicks() * 0.52);
        StormCore.Center atPeak = core.centerAt(peakTick);

        assertTrue(Math.abs(atPeak.x()) < 2.0, "Storm should reach the anchor near peak, got x=" + atPeak.x());
    }

    @Test
    void naturalSpawnScheduleUsesActiveTicksAndResetsWithInitialGrace() {
        DimensionWeatherState state = new DimensionWeatherState(123L);
        assertEquals(2400L, state.getNextNaturalSpawnActiveTick());

        state.setNextNaturalSpawnActiveTick(9000L);
        state.resetProgression();

        assertEquals(2400L, state.getNextNaturalSpawnActiveTick());
    }

    @Test
    void autoPhaseRestoresLifecycleAfterManualOverride() {
        DimensionWeatherState state = new DimensionWeatherState(555L);
        StormCore core = state.spawnCoreUpwind(
                WeatherId.ION_STORM, 0.0, 0.0, 0.0, 0.0, 0L, null
        );
        StormCore pinned = core.withPhaseOverride(WeatherPhase.RUPTURE, 0L);

        assertEquals(WeatherPhase.RUPTURE, pinned.phaseAt(100L));
        assertEquals(WeatherPhase.fromProgress(100.0 / core.lifetimeTicks()),
                pinned.withAutoPhase().phaseAt(100L));
    }
}
