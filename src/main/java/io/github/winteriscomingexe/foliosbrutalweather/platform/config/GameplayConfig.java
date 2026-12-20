package io.github.winteriscomingexe.foliosbrutalweather.platform.config;

import io.github.winteriscomingexe.foliosbrutalweather.FoliosBrutalWeather;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Per-world authoritative server configuration (stored in saves/<world>/serverconfig/ and auto-synced).
 * To seed defaults for every new world, copy into the instance's defaultconfigs/ folder.
 */
public final class GameplayConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.IntValue STARTER_GRACE_DAYS;
    public static final ModConfigSpec.BooleanValue PAUSE_EMPTY_DIMENSIONS;

    public static final ModConfigSpec.BooleanValue ALLOW_TERRAIN_DAMAGE;
    public static final ModConfigSpec.IntValue PER_TICK_EDIT_BUDGET;

    public static final ModConfigSpec.IntValue STRIKE_TELEGRAPH_TICKS;
    public static final ModConfigSpec.BooleanValue VIOLENT_PEAK_BLOCKS_SLEEP;

    public static final ModConfigSpec SPEC;

    static {
        BUILDER.comment("Active-tick progression pacing (immune to bed sleep skips and /time set).")
                .push("progression");
        STARTER_GRACE_DAYS = BUILDER
                .comment("Active world days before brutal storms enter rotation.")
                .defineInRange("starterGraceDays", 2, 0, 30);
        PAUSE_EMPTY_DIMENSIONS = BUILDER
                .comment("Pause weather progression in dimensions with no players online.")
                .define("pauseEmptyDimensions", true);
        BUILDER.pop();

        BUILDER.comment("Default brutal terrain-interaction policy (material stability & edit budgets).")
                .push("destruction");
        ALLOW_TERRAIN_DAMAGE = BUILDER
                .comment("Master toggle for brutal weather block damage (hail panes, fires, etc.).")
                .define("allowTerrainDamage", true);
        PER_TICK_EDIT_BUDGET = BUILDER
                .comment("Maximum weather-driven block edits allowed per server tick to protect MSPT.")
                .defineInRange("perTickEditBudget", 24, 1, 256);
        BUILDER.pop();

        BUILDER.comment("Survival fairness and counterplay rules.")
                .push("balance");
        STRIKE_TELEGRAPH_TICKS = BUILDER
                .comment("Warning ticks before a targeted lightning strike lands (20 ticks = 1 second).")
                .defineInRange("strikeTelegraphTicks", 18, 10, 60);
        VIOLENT_PEAK_BLOCKS_SLEEP = BUILDER
                .comment("Prevent skipping violent storm peaks with beds (respawn point still updates).")
                .define("violentPeakBlocksSleep", true);
        BUILDER.pop();

        SPEC = BUILDER.build();
    }

    private GameplayConfig() {
    }

    public static void validateAndLog() {
        int grace = STARTER_GRACE_DAYS.get();
        int budget = PER_TICK_EDIT_BUDGET.get();
        int telegraph = STRIKE_TELEGRAPH_TICKS.get();
        if (telegraph < 14) {
            FoliosBrutalWeather.LOGGER.warn(
                    "strikeTelegraphTicks={} is very short (<0.7s); lightning dodging will be extremely tight.",
                    telegraph
            );
        }
        FoliosBrutalWeather.LOGGER.debug(
                "GameplayConfig ready: graceDays={}, pauseEmpty={}, terrainDamage={}, editBudget={}, telegraphTicks={}, blocksSleep={}",
                grace,
                PAUSE_EMPTY_DIMENSIONS.get(),
                ALLOW_TERRAIN_DAMAGE.get(),
                budget,
                telegraph,
                VIOLENT_PEAK_BLOCKS_SLEEP.get()
        );
    }
}
