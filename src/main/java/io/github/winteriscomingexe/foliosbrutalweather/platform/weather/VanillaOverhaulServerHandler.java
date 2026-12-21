package io.github.winteriscomingexe.foliosbrutalweather.platform.weather;

import io.github.winteriscomingexe.foliosbrutalweather.core.ModConstants;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;
import io.github.winteriscomingexe.foliosbrutalweather.core.hazard.ShelterState;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.CoreSample;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.DimensionWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.platform.config.GameplayConfig;
import io.github.winteriscomingexe.foliosbrutalweather.platform.events.ShelterEvaluator;
import io.github.winteriscomingexe.foliosbrutalweather.platform.events.WeatherServerManager;
import io.github.winteriscomingexe.foliosbrutalweather.platform.persistence.WeatherSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.List;
import java.util.Random;

/**
 * Server mechanics for the 4 Vanilla Overhauls:
 * - Heavy Downpour: Beehive & Soul-Campfire safe extinguishing + farmland hydration payoff.
 * - Whiteout Blizzard: Cached heat proximity (lava warms!) + Powder-Snow safe freezing + low-vis mob stealth.
 * Zero full-chunk scans; strictly sparse random probes around active players.
 */
public final class VanillaOverhaulServerHandler {
    private static final ResourceLocation VISIBILITY_BLIND_ID =
            ResourceLocation.fromNamespaceAndPath(ModConstants.MOD_ID, "weather_low_visibility");
    private static final AttributeModifier VISIBILITY_MOD =
            new AttributeModifier(VISIBILITY_BLIND_ID, -0.45, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

    private VanillaOverhaulServerHandler() {
    }

    public static void onLevelTickPost(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) {
            return;
        }
        if (level.players().isEmpty()) return;

        long now = level.getGameTime();
        DimensionWeatherState state = WeatherSavedData.get(level).state();
        if (state.getActiveCores().isEmpty()) {
            // Cleanup stale follow-range modifiers smoothly once storms pass.
            if (now % 40L == 0L) {
                for (ServerPlayer player : level.players()) {
                    clearMobVisibilityNear(level, player);
                }
            }
            return;
        }

        Random rng = new Random(now ^ 0x51A7BEEFL);
        for (ServerPlayer player : level.players()) {
            CoreSample sample = DimensionWeatherState.evaluateFromCores(
                    state.getActiveCores(), player.getX(), player.getY(), player.getZ(), now,
                    WeatherServerManager.resolveBiomeCategory(level, player.blockPosition())
            );
            if (!sample.hasActiveStorm() || sample.inEye()) {
                if (now % 20L == 0L) clearMobVisibilityNear(level, player);
                continue;
            }

            WeatherId w = sample.dominantWeather();
            if (w == WeatherId.HEAVY_DOWNPOUR || w == WeatherId.SUPERCELL_TEMPEST) {
                if (now % 10L == 0L) {
                    runDownpourProbes(level, player, rng, sample.intensity());
                }
            }
            if (w == WeatherId.WHITEOUT_BLIZZARD) {
                if (now % 4L == 0L) {
                    tickBlizzardChill(level, player, sample, now);
                }
            }
            if (now % 20L == 0L) {
                boolean lowVis = (w == WeatherId.WHITEOUT_BLIZZARD || w == WeatherId.SANDSTORM_HABOOB)
                        && sample.intensity() >= 0.45;
                updateMobVisibilityNear(level, player, lowVis);
            }
        }
    }

    private static void runDownpourProbes(ServerLevel level, ServerPlayer player, Random rng, double intensity) {
        if (intensity < 0.35) return;
        // 3 sparse probes per call -> ~0.001 ms TPS cost (zero chunk scans!).
        for (int i = 0; i < 3; i++) {
            int x = (int) Math.floor(player.getX()) + rng.nextInt(33) - 16;
            int z = (int) Math.floor(player.getZ()) + rng.nextInt(33) - 16;
            if (!level.getChunkSource().hasChunk(x >> 4, z >> 4)) continue;

            int topY = level.getChunk(x >> 4, z >> 4).getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15) - 1;
            if (topY <= level.getMinBuildHeight()) continue;
            BlockPos pos = new BlockPos(x, topY, z);
            BlockState bs = level.getBlockState(pos);

            // Risk/Reward payoff: heavy downpour hydrates exposed farmland & nudges crop growth slightly.
            if (bs.getBlock() instanceof FarmBlock && bs.getValue(FarmBlock.MOISTURE) < 7) {
                level.setBlock(pos, bs.setValue(FarmBlock.MOISTURE, 7), 2);
                continue;
            }
            if (bs.getBlock() instanceof CropBlock crop && !crop.isMaxAge(bs) && rng.nextDouble() < 0.08 * intensity) {
                int age = bs.getValue(CropBlock.AGE);
                if (age < crop.getMaxAge()) {
                    level.setBlock(pos, bs.setValue(CropBlock.AGE, age + 1), 2);
                }
                continue;
            }

            // Beehive-safe & Soul-Campfire-immune extinguishing (only unroofed normal campfires!).
            if (GameplayConfig.DOWNPOUR_EXTINGUISHES_CAMPFIRES.get()
                    && bs.is(Blocks.CAMPFIRE)
                    && bs.hasProperty(CampfireBlock.LIT)
                    && bs.getValue(CampfireBlock.LIT)
                    && rng.nextDouble() < 0.22 * intensity) {
                BlockState above = level.getBlockState(pos.above());
                if (above.is(BlockTags.BEEHIVES) || above.blocksMotion()) {
                    continue;
                }
                CampfireBlock.dowse(null, level, pos, bs);
                level.setBlock(pos, bs.setValue(CampfireBlock.LIT, false), 3);
            }
        }
    }

    private static void tickBlizzardChill(ServerLevel level, ServerPlayer player, CoreSample sample, long now) {
        if (!GameplayConfig.BLIZZARD_FREEZING_ENABLED.get()) return;
        if (player.isCreative() || player.isSpectator() || WeatherServerManager.isInHazardGrace(player, now)) return;
        // Avoid double-stacking with vanilla Powder Snow!
        if (player.isInPowderSnow) return;

        ShelterState shelter = ShelterEvaluator.evaluate(level, player);
        boolean nearHeat = ThermalHeatCache.isNearHeatSource(level, player);

        // Law 1: real lava/campfires/furnaces OR enclosed deep shelters warm you rapidly!
        if (nearHeat || shelter.isDeepIndoor() || (shelter.isDryFromVerticalRain() && sample.anomalyFactor() < 0.65)) {
            int cur = player.getTicksFrozen();
            if (cur > 0) {
                player.setTicksFrozen(Math.max(0, cur - 10));
            }
            return;
        }

        // Respects vanilla leather armor (FREEZE_IMMUNE_WEARABLES) natively via canFreeze()!
        if (!player.canFreeze()) {
            return;
        }

        if (sample.intensity() < 0.45) return;
        boolean rupture = sample.anomalyFactor() >= 0.70;
        // Gentle rate indoors under glass during extreme anomaly vs harsher exposed outdoor wind.
        int add = shelter.isDryFromVerticalRain() ? 2 : (rupture ? 8 : 5);
        int cap = player.getTicksRequiredToFreeze() + (rupture ? 36 : 12);
        player.setTicksFrozen(Math.min(cap, player.getTicksFrozen() + add));
    }

    private static void updateMobVisibilityNear(ServerLevel level, ServerPlayer player, boolean applyBlind) {
        AABB box = player.getBoundingBox().inflate(32.0, 12.0, 32.0);
        List<Monster> monsters = level.getEntitiesOfClass(Monster.class, box);
        for (Monster mob : monsters) {
            AttributeInstance attr = mob.getAttribute(Attributes.FOLLOW_RANGE);
            if (attr == null) continue;
            boolean has = attr.hasModifier(VISIBILITY_BLIND_ID);
            if (applyBlind && !has) {
                attr.addTransientModifier(VISIBILITY_MOD);
            } else if (!applyBlind && has) {
                attr.removeModifier(VISIBILITY_BLIND_ID);
            }
        }
    }

    private static void clearMobVisibilityNear(ServerLevel level, ServerPlayer player) {
        updateMobVisibilityNear(level, player, false);
    }

    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        ThermalHeatCache.removePlayer(event.getEntity().getUUID());
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        ThermalHeatCache.clear();
    }
}
