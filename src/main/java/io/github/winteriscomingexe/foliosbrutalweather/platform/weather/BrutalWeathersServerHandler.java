package io.github.winteriscomingexe.foliosbrutalweather.platform.weather;

import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;
import io.github.winteriscomingexe.foliosbrutalweather.core.hazard.MaterialStability;
import io.github.winteriscomingexe.foliosbrutalweather.core.hazard.ShelterState;
import io.github.winteriscomingexe.foliosbrutalweather.core.hazard.TerrainDamageQueue;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.CoreSample;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.DimensionWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.platform.config.GameplayConfig;
import io.github.winteriscomingexe.foliosbrutalweather.platform.events.ShelterEvaluator;
import io.github.winteriscomingexe.foliosbrutalweather.platform.events.WeatherServerManager;
import io.github.winteriscomingexe.foliosbrutalweather.platform.persistence.WeatherSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Grouped brutal server mechanics for Hailstorm & Ashfall/Ember, plus budgeted TerrainDamageQueue.
 * (Sandstorm player wind push runs cleanly client-side inside BrutalClientEffects to eliminate
 * 20 pkt/s ServerPlayer hurtMarked rubberbanding!)
 */
public final class BrutalWeathersServerHandler {
    private static final TagKey<Block> C_GLASS_PANES =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("c", "glass_panes"));

    private static final TerrainDamageQueue EDIT_QUEUE = new TerrainDamageQueue();
    private static final Map<Long, Integer> HAIL_PANES_BROKEN_BY_CORE = new ConcurrentHashMap<>();
    private static final Map<Long, Integer> EMBER_FIRES_BY_CORE = new ConcurrentHashMap<>();

    private BrutalWeathersServerHandler() {
    }

    public static void onLevelTickPost(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) {
            return;
        }
        EDIT_QUEUE.drainUpTo(GameplayConfig.PER_TICK_EDIT_BUDGET.get());

        long now = level.getGameTime();
        if (level.players().isEmpty()) return;

        DimensionWeatherState state = WeatherSavedData.get(level).state();
        if (state.getActiveCores().isEmpty()) {
            if (now % 100L == 0L) {
                HAIL_PANES_BROKEN_BY_CORE.clear();
                EMBER_FIRES_BY_CORE.clear();
            }
            return;
        }

        Random rng = new Random(now ^ 0xA54F411L);
        for (ServerPlayer player : level.players()) {
            CoreSample sample = DimensionWeatherState.evaluateFromCores(
                    state.getActiveCores(), player.getX(), player.getY(), player.getZ(), now,
                    WeatherServerManager.resolveBiomeCategory(level, player.blockPosition())
            );
            if (!sample.hasActiveStorm() || sample.inEye()) continue;

            WeatherId weather = sample.dominantWeather();
            if (weather == WeatherId.HAILSTORM) {
                tickHailstorm(level, player, sample, now, rng);
            } else if (weather == WeatherId.ASHFALL_EMBER) {
                tickAshfall(level, player, sample, now, rng);
            }
        }
    }

    private static void tickHailstorm(ServerLevel level, ServerPlayer player, CoreSample sample, long now, Random rng) {
        boolean anomaly = sample.anomalyFactor() >= 0.65;
        boolean suspended = MaterialStability.isHailSuspendedPhase(now, anomaly);

        if (MaterialStability.isHailDamageTick(now, anomaly) && sample.intensity() >= 0.40) {
            if (!player.isCreative() && !player.isSpectator() && !WeatherServerManager.isInHazardGrace(player, now)) {
                ShelterState shelter = ShelterEvaluator.evaluate(level, player);
                boolean shieldUp = MaterialStability.isBlockingOverheadHail(player.isBlocking(), player.getXRot());
                if (!shelter.isDryFromVerticalRain() && !shieldUp) {
                    float damage = (anomaly && Math.floorMod(now, 96L) >= 82L) ? 2.0f : 1.0f;
                    player.hurt(level.damageSources().source(ModDamageTypes.HAILSTONE), damage);
                }
            }
        }

        // Fixed LCM cadence bug: mob hail ticks cleanly every 20 ticks outside suspended freeze hush.
        if (!suspended && sample.intensity() >= 0.40 && now % 20L == 0L) {
            AABB box = player.getBoundingBox().inflate(28.0, 10.0, 28.0);
            List<Monster> mobs = level.getEntitiesOfClass(Monster.class, box);
            for (Monster mob : mobs) {
                if (((mob.getId() + (now / 20L)) & 1L) != 0L) continue;
                if (!ShelterEvaluator.evaluate(level, mob).isDryFromVerticalRain()) {
                    mob.hurt(level.damageSources().source(ModDamageTypes.HAILSTONE), 1.0f);
                }
            }
        }

        if (GameplayConfig.ALLOW_TERRAIN_DAMAGE.get()
                && GameplayConfig.HAIL_GLASS_SHATTERING.get()
                && sample.intensity() >= 0.72
                && now % 25L == 0L) {
            int maxPanes = GameplayConfig.MAX_HAIL_PANES_PER_STORM.get();
            int used = HAIL_PANES_BROKEN_BY_CORE.getOrDefault(sample.dominantCoreId(), 0);
            if (used >= maxPanes) return;

            int x = (int) Math.floor(player.getX()) + rng.nextInt(25) - 12;
            int z = (int) Math.floor(player.getZ()) + rng.nextInt(25) - 12;
            if (!level.getChunkSource().hasChunk(x >> 4, z >> 4)) return;
            int topY = level.getChunk(x >> 4, z >> 4)
                    .getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15) - 1;
            if (topY <= level.getMinBuildHeight()) return;
            BlockPos pos = new BlockPos(x, topY, z);
            if (level.getBlockState(pos).is(C_GLASS_PANES)) {
                HAIL_PANES_BROKEN_BY_CORE.put(sample.dominantCoreId(), used + 1);
                EDIT_QUEUE.enqueue(() -> {
                    if (level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
                            && level.getBlockState(pos).is(C_GLASS_PANES)) {
                        level.destroyBlock(pos, false);
                    }
                });
            }
        }
    }

    private static void tickAshfall(ServerLevel level, ServerPlayer player, CoreSample sample, long now, Random rng) {
        boolean rainCancelled = "rain_cancels_ash".equals(sample.synergyId());

        if (!rainCancelled
                && sample.anomalyFactor() >= 0.72
                && now % 40L == 0L
                && !player.isCreative() && !player.isSpectator()
                && !WeatherServerManager.isInHazardGrace(player, now)) {
            ShelterState shelter = ShelterEvaluator.evaluate(level, player);
            if (!shelter.isDryFromVerticalRain() && shelter != ShelterState.SUBMERGED_WATER) {
                ItemStack helmet = player.getItemBySlot(EquipmentSlot.HEAD);
                int respiration = 0;
                if (!helmet.isEmpty()) {
                    var enchantment = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                            .getOrThrow(Enchantments.RESPIRATION);
                    respiration = EnchantmentHelper.getItemEnchantmentLevel(enchantment, helmet);
                }
                if (respiration < 2) {
                    player.hurt(level.damageSources().source(ModDamageTypes.ASH_CHOKE),
                            respiration == 1 ? 0.5f : 1.0f);
                }
            }
        }

        if (rainCancelled
                || !GameplayConfig.ALLOW_TERRAIN_DAMAGE.get()
                || !GameplayConfig.ASHFALL_EMBER_FIRES.get()
                || !level.getGameRules().getBoolean(GameRules.RULE_DOFIRETICK)
                || sample.intensity() < 0.60
                || now % 40L != 0L) {
            return;
        }

        int maxFires = GameplayConfig.MAX_EMBER_FIRES_PER_CORE.get();
        int used = EMBER_FIRES_BY_CORE.getOrDefault(sample.dominantCoreId(), 0);
        if (used >= maxFires) return;

        int x = (int) Math.floor(player.getX()) + rng.nextInt(49) - 24;
        int z = (int) Math.floor(player.getZ()) + rng.nextInt(49) - 24;
        if (!level.getChunkSource().hasChunk(x >> 4, z >> 4)) return;
        int topY = level.getChunk(x >> 4, z >> 4).getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
        BlockPos firePos = new BlockPos(x, topY, z);
        BlockState below = level.getBlockState(firePos.below());
        if (below.is(Blocks.WATER) || !below.isFlammable(level, firePos.below(), Direction.UP)) return;

        if (level.getBlockState(firePos).isAir() && BaseFireBlock.canBePlacedAt(level, firePos, Direction.UP)) {
            EMBER_FIRES_BY_CORE.put(sample.dominantCoreId(), used + 1);
            EDIT_QUEUE.enqueue(() -> {
                if (level.getChunkSource().hasChunk(firePos.getX() >> 4, firePos.getZ() >> 4)
                        && level.getBlockState(firePos).isAir()
                        && BaseFireBlock.canBePlacedAt(level, firePos, Direction.UP)) {
                    level.setBlockAndUpdate(firePos, BaseFireBlock.getState(level, firePos));
                }
            });
        }
    }

    public static int pendingEditCount() {
        return EDIT_QUEUE.size();
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        EDIT_QUEUE.clear();
        HAIL_PANES_BROKEN_BY_CORE.clear();
        EMBER_FIRES_BY_CORE.clear();
    }
}
