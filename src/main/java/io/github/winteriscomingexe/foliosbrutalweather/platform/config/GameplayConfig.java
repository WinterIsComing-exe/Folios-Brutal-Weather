package io.github.winteriscomingexe.foliosbrutalweather.platform.config;

import io.github.winteriscomingexe.foliosbrutalweather.FoliosBrutalWeather;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.EscalationModel;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Per-world authoritative server configuration (stored in saves/<world>/serverconfig/ and auto-synced).
 * To seed defaults for every new world, copy into the instance's defaultconfigs/ folder.
 */
public final class GameplayConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.EnumValue<EscalationModel.Mode> ESCALATION_MODE;
    public static final ModConfigSpec.IntValue LOCKED_TIER;
    public static final ModConfigSpec.IntValue STARTER_GRACE_DAYS;
    public static final ModConfigSpec.IntValue MAX_CORES_PER_CLUSTER;
    public static final ModConfigSpec.IntValue CALM_RELIEF_EVERY;
    public static final ModConfigSpec.BooleanValue PAUSE_EMPTY_DIMENSIONS;

    public static final ModConfigSpec.BooleanValue ALLOW_TERRAIN_DAMAGE;
    public static final ModConfigSpec.IntValue PER_TICK_EDIT_BUDGET;
    public static final ModConfigSpec.BooleanValue DOWNPOUR_EXTINGUISHES_CAMPFIRES;
    public static final ModConfigSpec.BooleanValue HAIL_GLASS_SHATTERING;
    public static final ModConfigSpec.IntValue MAX_HAIL_PANES_PER_STORM;
    public static final ModConfigSpec.BooleanValue ASHFALL_EMBER_FIRES;
    public static final ModConfigSpec.IntValue MAX_EMBER_FIRES_PER_CORE;

    public static final ModConfigSpec.IntValue STRIKE_TELEGRAPH_TICKS;
    public static final ModConfigSpec.BooleanValue VIOLENT_PEAK_BLOCKS_SLEEP;
    public static final ModConfigSpec.BooleanValue BLIZZARD_FREEZING_ENABLED;
    public static final ModConfigSpec.BooleanValue ACID_TARGETS_ANIMALS;
    public static final ModConfigSpec.BooleanValue ACID_ARMOR_WEAR;

    public static final ModConfigSpec SPEC;

    static {
        BUILDER.comment("Active-tick progression pacing (immune to bed sleep skips and /time set).")
                .push("progression");
        ESCALATION_MODE = BUILDER
                .comment("Progression style: SAWTOOTH_WAVE (recommended), PURE_RANDOM, or LOCKED_TIER.")
                .defineEnum("escalationMode", EscalationModel.Mode.SAWTOOTH_WAVE);
        LOCKED_TIER = BUILDER
                .comment("Tier used when escalationMode is LOCKED_TIER (0 = gentle, 3 = Ion Storms unlocked).")
                .defineInRange("lockedTier", 2, 0, 3);
        STARTER_GRACE_DAYS = BUILDER
                .comment("Active world days before brutal storms enter rotation.")
                .defineInRange("starterGraceDays", 2, 0, 30);
        MAX_CORES_PER_CLUSTER = BUILDER
                .comment("Maximum concurrent traveling storm cores per active player cluster.")
                .defineInRange("maxCoresPerCluster", 2, 0, 4);
        CALM_RELIEF_EVERY = BUILDER
                .comment("Schedule a calm relief window after this many brutal storm fronts (0 = disable).")
                .defineInRange("calmReliefEvery", 3, 0, 12);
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
        DOWNPOUR_EXTINGUISHES_CAMPFIRES = BUILDER
                .comment("Extinguish exposed unroofed normal campfires during heavy rain (Beehives & Soul Campfires stay safe).")
                .define("downpourExtinguishesCampfires", true);
        HAIL_GLASS_SHATTERING = BUILDER
                .comment("Allow Hailstorms to sparsely shatter exposed thin glass panes (c:glass_panes).")
                .define("hailGlassShattering", true);
        MAX_HAIL_PANES_PER_STORM = BUILDER
                .comment("Maximum thin glass panes a single Hailstorm core may shatter (prevents greenhouse wipeouts).")
                .defineInRange("maxHailPanesPerStorm", 4, 0, 32);
        ASHFALL_EMBER_FIRES = BUILDER
                .comment("Allow Ashfall embers to ignite exposed flammable tops (always respects doFireTick).")
                .define("ashfallEmberFires", true);
        MAX_EMBER_FIRES_PER_CORE = BUILDER
                .comment("Maximum ember ignitions per Ashfall core (prevents wildfire lag cascades).")
                .defineInRange("maxEmberFiresPerCore", 5, 0, 24);
        BUILDER.pop();

        BUILDER.comment("Survival fairness and counterplay rules.")
                .push("balance");
        STRIKE_TELEGRAPH_TICKS = BUILDER
                .comment("Warning ticks before a targeted lightning strike lands (20 ticks = 1 second).")
                .defineInRange("strikeTelegraphTicks", 18, 10, 60);
        VIOLENT_PEAK_BLOCKS_SLEEP = BUILDER
                .comment("Prevent skipping violent storm peaks with beds (respawn point still updates).")
                .define("violentPeakBlocksSleep", true);
        BLIZZARD_FREEZING_ENABLED = BUILDER
                .comment("Apply outdoor freezing buildup during Whiteout Blizzards (warmed by lava, fire, campfires & leather).")
                .define("blizzardFreezingEnabled", true);
        ACID_TARGETS_ANIMALS = BUILDER
                .comment("Allow Acid Squalls to hurt unroofed farm animals (roofed barns are always safe).")
                .define("acidTargetsAnimals", true);
        ACID_ARMOR_WEAR = BUILDER
                .comment("Allow Acid Squalls to gently wear worn non-Netherite armor down to a safe 5% floor.")
                .define("acidArmorWear", true);
        BUILDER.pop();

        SPEC = BUILDER.build();
    }

    private GameplayConfig() {
    }

    public static void validateAndLog() {
        int telegraph = STRIKE_TELEGRAPH_TICKS.get();
        if (telegraph < 14) {
            FoliosBrutalWeather.LOGGER.warn(
                    "strikeTelegraphTicks={} is very short (<0.7s); lightning dodging will be extremely tight.",
                    telegraph
            );
        }
        FoliosBrutalWeather.LOGGER.debug(
                "GameplayConfig ready: mode={}, lockedTier={}, graceDays={}, maxCores={}, reliefEvery={}, terrainDamage={}",
                ESCALATION_MODE.get(), LOCKED_TIER.get(), STARTER_GRACE_DAYS.get(),
                MAX_CORES_PER_CLUSTER.get(), CALM_RELIEF_EVERY.get(), ALLOW_TERRAIN_DAMAGE.get()
        );
    }
}
