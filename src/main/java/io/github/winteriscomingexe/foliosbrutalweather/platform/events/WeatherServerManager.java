package io.github.winteriscomingexe.foliosbrutalweather.platform.events;

import io.github.winteriscomingexe.foliosbrutalweather.api.WeatherSnapshot;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.BiomeCategory;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.CoreSample;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.DimensionWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.EscalationModel;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.StormCore;
import io.github.winteriscomingexe.foliosbrutalweather.platform.config.GameplayConfig;
import io.github.winteriscomingexe.foliosbrutalweather.platform.network.NetworkBridge;
import io.github.winteriscomingexe.foliosbrutalweather.platform.persistence.WeatherSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.neoforge.event.entity.player.CanPlayerSleepEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Authoritative Overworld simulation driver: cluster anchoring, heartbeats, login grace & sleep policy.
 * Holds ZERO static ServerLevel/Player references (safe across singleplayer world switches).
 */
public final class WeatherServerManager {
    private static final double CLUSTER_RADIUS = 1024.0;
    private static final int CLUSTER_CHECK_INTERVAL = 100;
    private static final int HEARTBEAT_INTERVAL = 80;
    private static final int DIRTY_FLUSH_INTERVAL = 1200;
    private static final int LOGIN_GRACE_TICKS = 80;

    private static final Map<UUID, Long> HAZARD_GRACE_UNTIL_TICK = new ConcurrentHashMap<>();

    private WeatherServerManager() {
    }

    public static void onLevelTickPost(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        // v1.0 focuses on Overworld perfection; Nether/End weather slots in cleanly during v1.1+.
        if (level.dimension() != Level.OVERWORLD) {
            return;
        }

        if (GameplayConfig.PAUSE_EMPTY_DIMENSIONS.get() && level.players().isEmpty()) {
            return;
        }

        WeatherSavedData data = WeatherSavedData.get(level);
        DimensionWeatherState state = data.state();
        long gameTick = level.getGameTime();

        boolean tierChanged = state.advanceClock(
                GameplayConfig.STARTER_GRACE_DAYS.get(),
                GameplayConfig.ESCALATION_MODE.get(),
                GameplayConfig.LOCKED_TIER.get()
        );

        // Expire old storm cores and notify clients cleanly.
        List<Long> beforeIds = new ArrayList<>();
        for (StormCore c : state.getActiveCores()) {
            beforeIds.add(c.coreId());
        }
        boolean pruned = state.pruneExpiredCores(gameTick);
        if (pruned) {
            for (Long oldId : beforeIds) {
                boolean stillHere = state.getActiveCores().stream().anyMatch(c -> c.coreId() == oldId);
                if (!stillHere) {
                    NetworkBridge.broadcastCoreRemoval(level, gameTick, oldId);
                }
            }
        }

        // Cluster-anchored upwind storm spawning (never homing directly onto beds!).
        if (gameTick % CLUSTER_CHECK_INTERVAL == 0L
                && !level.players().isEmpty()
                && state.getActiveAccumulatedTicks() >= state.getNextNaturalSpawnActiveTick()) {
            manageClusterSpawns(level, state, gameTick);
        }

        // Mirror outgoing flags cleanly without modifying disk doWeatherCycle gamerule.
        if (gameTick % 20L == 0L) {
            VanillaWeatherBridge.syncMirror(level, state, gameTick);
        }

        // Periodic compact heartbeat prevents slow TPS drift between client & server.
        if (tierChanged) {
            NetworkBridge.broadcastFullSnapshot(level, buildSnapshot(level, state));
        } else if (gameTick % HEARTBEAT_INTERVAL == 0L) {
            for (StormCore core : state.getActiveCores()) {
                NetworkBridge.broadcastCoreUpsert(level, gameTick, core);
            }
        }

        // Throttled autosave marking (~60s max for clock heartbeats, instant on real state changes).
        if (gameTick % DIRTY_FLUSH_INTERVAL == 0L) {
            state.markDirty();
        }
        data.flushDirtyFlag();
    }

    private static void manageClusterSpawns(ServerLevel level, DimensionWeatherState state, long gameTick) {
        int maxPerCluster = GameplayConfig.MAX_CORES_PER_CLUSTER.get();
        if (maxPerCluster <= 0) return;

        Random rng = state.nextRandom();
        long activeTick = state.getActiveAccumulatedTicks();
        boolean inGrace = EscalationModel.isInStarterGrace(
                activeTick,
                GameplayConfig.STARTER_GRACE_DAYS.get(),
                GameplayConfig.ESCALATION_MODE.get()
        );
        long baseCooldown = state.getCalmWindowRemainingTicks() > 0L
                ? 6000L
                : (inGrace ? 5400L : 3000L);
        long nextSpawnActiveTick = activeTick + baseCooldown + rng.nextInt(4200);

        List<List<ServerPlayer>> clusters = buildClusters(level.players());
        for (List<ServerPlayer> cluster : clusters) {
            double avgX = 0.0;
            double avgZ = 0.0;
            for (ServerPlayer p : cluster) {
                avgX += p.getX();
                avgZ += p.getZ();
            }
            avgX /= cluster.size();
            avgZ /= cluster.size();

            int nearbyActive = 0;
            for (StormCore core : state.getActiveCores()) {
                StormCore.Center c = core.centerAt(gameTick);
                if (Math.hypot(avgX - c.x(), avgZ - c.z()) <= core.falloffRadius() + 700.0) {
                    nearbyActive++;
                }
            }
            if (nearbyActive >= maxPerCluster) {
                continue;
            }

            BiomeCategory biome = resolveBiomeCategory(level, BlockPos.containing(avgX, 64, avgZ));
            WeatherId next = state.rollNextForecast(biome, GameplayConfig.CALM_RELIEF_EVERY.get());
            if (next == WeatherId.CLEAR) {
                state.setNextNaturalSpawnActiveTick(nextSpawnActiveTick);
                return;
            }

            double heading = rng.nextDouble() * Math.PI * 2.0;
            double spawnDist = next.defaultFalloffRadius() + 260.0 + rng.nextDouble() * 200.0;
            StormCore spawned = state.spawnCoreUpwind(next, avgX, avgZ, spawnDist, heading, gameTick, null);
            state.setNextNaturalSpawnActiveTick(nextSpawnActiveTick);
            NetworkBridge.broadcastCoreUpsert(level, gameTick, spawned);
            return;
        }
    }

    private static List<List<ServerPlayer>> buildClusters(List<ServerPlayer> players) {
        List<List<ServerPlayer>> clusters = new ArrayList<>();
        for (ServerPlayer p : players) {
            boolean placed = false;
            for (List<ServerPlayer> cluster : clusters) {
                ServerPlayer anchor = cluster.get(0);
                if (Math.hypot(p.getX() - anchor.getX(), p.getZ() - anchor.getZ()) <= CLUSTER_RADIUS) {
                    cluster.add(p);
                    placed = true;
                    break;
                }
            }
            if (!placed) {
                List<ServerPlayer> fresh = new ArrayList<>();
                fresh.add(p);
                clusters.add(fresh);
            }
        }
        return clusters;
    }

    public static BiomeCategory resolveBiomeCategory(ServerLevel level, BlockPos pos) {
        if (!level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) {
            return BiomeCategory.TEMPERATE;
        }
        Holder<Biome> holder = level.getBiome(pos);
        Biome biome = holder.value();
        Biome.Precipitation precip = biome.getPrecipitationAt(pos);
        float temp = biome.getBaseTemperature();

        if (precip == Biome.Precipitation.SNOW || temp <= 0.15f) {
            return BiomeCategory.COLD_SNOWY;
        }
        if (holder.is(BiomeTags.IS_BADLANDS) || (precip == Biome.Precipitation.NONE && temp >= 1.2f)) {
            return BiomeCategory.ARID;
        }
        if (holder.is(BiomeTags.IS_SAVANNA)) {
            return BiomeCategory.ARID;
        }
        if (holder.is(BiomeTags.IS_JUNGLE) || holder.is(BiomeTags.IS_OCEAN) || holder.is(BiomeTags.IS_RIVER)) {
            return BiomeCategory.WET_LUSH;
        }
        if (temp >= 0.95f && precip == Biome.Precipitation.NONE) {
            return BiomeCategory.VOLCANIC_WARM;
        }
        return BiomeCategory.TEMPERATE;
    }

    public static WeatherSnapshot buildSnapshot(ServerLevel level, DimensionWeatherState state) {
        boolean inGrace = EscalationModel.isInStarterGrace(
                state.getActiveAccumulatedTicks(),
                GameplayConfig.STARTER_GRACE_DAYS.get(),
                GameplayConfig.ESCALATION_MODE.get()
        );
        return new WeatherSnapshot(
                level.getGameTime(),
                state.getActiveAccumulatedTicks(),
                state.getCurrentTier(),
                inGrace,
                state.getCalmWindowRemainingTicks(),
                state.getActiveCores(),
                state.getForecastQueue().view()
        );
    }

    public static boolean isInHazardGrace(ServerPlayer player, long gameTick) {
        Long until = HAZARD_GRACE_UNTIL_TICK.get(player.getUUID());
        return until != null && gameTick < until;
    }

    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ServerLevel overworld = player.server.overworld();
            HAZARD_GRACE_UNTIL_TICK.put(player.getUUID(), overworld.getGameTime() + LOGIN_GRACE_TICKS);
            syncPlayerIfOverworld(player);
        }
    }

    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            HAZARD_GRACE_UNTIL_TICK.put(player.getUUID(), player.server.overworld().getGameTime() + LOGIN_GRACE_TICKS);
            syncPlayerIfOverworld(player);
        }
    }

    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            HAZARD_GRACE_UNTIL_TICK.put(player.getUUID(), player.server.overworld().getGameTime() + LOGIN_GRACE_TICKS);
            syncPlayerIfOverworld(player);
        }
    }

    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        HAZARD_GRACE_UNTIL_TICK.remove(event.getEntity().getUUID());
    }

    public static void syncPlayerIfOverworld(ServerPlayer player) {
        if (player.serverLevel().dimension() == Level.OVERWORLD) {
            ServerLevel level = player.serverLevel();
            NetworkBridge.sendFullSnapshot(player, buildSnapshot(level, WeatherSavedData.get(level).state()));
        }
    }

    public static void onCanPlayerSleep(CanPlayerSleepEvent event) {
        if (!GameplayConfig.VIOLENT_PEAK_BLOCKS_SLEEP.get()) return;
        if (event.getProblem() != null) return;
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;

        ServerPlayer player = event.getEntity();
        DimensionWeatherState state = WeatherSavedData.get(level).state();
        CoreSample sample = DimensionWeatherState.evaluateFromCores(
                state.getActiveCores(), player.getX(), player.getY(), player.getZ(), level.getGameTime(),
                resolveBiomeCategory(level, player.blockPosition())
        );

        if (sample.isViolentPeak()) {
            // Chapter 0 Law 9: ALWAYS save respawn point cleanly even when violent storm denies skipping night!
            if (level.dimensionType().bedWorks()) {
                player.setRespawnPosition(level.dimension(), event.getPos(), player.getYRot(), false, true);
            }
            event.setProblem(Player.BedSleepingProblem.OTHER_PROBLEM);
            player.displayClientMessage(Component.translatable("message.foliosbrutalweather.sleep_blocked"), true);
        }
    }

    public static void onConfigReloaded(net.minecraft.server.MinecraftServer server) {
        if (server == null) return;
        ServerLevel overworld = server.overworld();
        if (overworld == null) return;
        WeatherSavedData data = WeatherSavedData.get(overworld);
        DimensionWeatherState state = data.state();
        NetworkBridge.broadcastFullSnapshot(overworld, buildSnapshot(overworld, state));
        data.flushDirtyFlag();
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        HAZARD_GRACE_UNTIL_TICK.clear();
        ShelterEvaluator.clearAll();
    }
}
