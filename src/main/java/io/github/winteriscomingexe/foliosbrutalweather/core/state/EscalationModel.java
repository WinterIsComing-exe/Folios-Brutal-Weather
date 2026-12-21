package io.github.winteriscomingexe.foliosbrutalweather.core.state;

/**
 * Active-tick Sawtooth Wave progression (immune to sleep skipping and /time set exploits).
 */
public final class EscalationModel {
    public enum Mode {
        SAWTOOTH_WAVE,
        PURE_RANDOM,
        LOCKED_TIER
    }

    public static final long TICKS_PER_ACTIVE_DAY = 24000L;

    private EscalationModel() {
    }

    public static int computeTier(long activeAccumulatedTicks, int starterGraceDays, Mode mode, int lockedTier) {
        if (mode == Mode.LOCKED_TIER) {
            return Math.max(0, Math.min(3, lockedTier));
        }
        if (mode == Mode.PURE_RANDOM) {
            long graceTicks = Math.max(0L, starterGraceDays) * TICKS_PER_ACTIVE_DAY;
            return activeAccumulatedTicks < graceTicks ? 0 : 3;
        }
        double activeDays = (double) Math.max(0L, activeAccumulatedTicks) / (double) TICKS_PER_ACTIVE_DAY;
        if (activeDays < Math.max(0, starterGraceDays)) return 0;
        if (activeDays < Math.max(7, starterGraceDays + 5)) return 1;
        if (activeDays < Math.max(16, starterGraceDays + 14)) return 2;
        return 3;
    }

    public static boolean isInStarterGrace(long activeAccumulatedTicks, int starterGraceDays, Mode mode) {
        if (mode == Mode.LOCKED_TIER) return false;
        return activeAccumulatedTicks < Math.max(0L, starterGraceDays) * TICKS_PER_ACTIVE_DAY;
    }

    public static long calmReliefDurationTicks(int currentTier) {
        return switch (Math.max(0, Math.min(3, currentTier))) {
            case 0 -> 8400L;
            case 1 -> 7200L;
            case 2 -> 6000L;
            default -> 4800L;
        };
    }

    public static boolean shouldEnterCalmRelief(int stormsSinceLastRelief, int reliefThreshold) {
        return reliefThreshold > 0 && stormsSinceLastRelief >= reliefThreshold;
    }
}
