package io.github.winteriscomingexe.foliosbrutalweather.platform.lightning;

import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;
import io.github.winteriscomingexe.foliosbrutalweather.core.lightning.BoltStyle;
import io.github.winteriscomingexe.foliosbrutalweather.core.lightning.StrikeBudgetManager;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.CoreSample;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.DimensionWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.platform.config.GameplayConfig;
import io.github.winteriscomingexe.foliosbrutalweather.platform.events.ShelterEvaluator;
import io.github.winteriscomingexe.foliosbrutalweather.platform.events.WeatherServerManager;
import io.github.winteriscomingexe.foliosbrutalweather.platform.network.NetworkBridge;
import io.github.winteriscomingexe.foliosbrutalweather.platform.persistence.WeatherSavedData;
import io.github.winteriscomingexe.foliosbrutalweather.platform.weather.ModDamageTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.animal.MushroomCow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightningRodBlock;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.Random;

/**
 * Authoritative zero-entity lightning scheduler with Telegraph / Pre-Echo lead,
 * O(log N) PoiManager Lightning Rod re-check at impact, and preserved vanilla couplings.
 * Ephemeral pending strikes are NEVER saved to disk (prevents reload-death bugs).
 */
public final class LightningServerEngine {
    private static final int ROD_CAPTURE_RADIUS = 128;
    private static final int MAX_PENDING_STRIKES = 64;
    private static final double BROADCAST_PADDING = 256.0;

    private record PendingStrike(
            long impactTick,
            double x,
            double y,
            double z,
            double broadcastRadius,
            boolean invertedPreEcho,
            boolean ghostFreeze,
            BoltStyle style,
            long seed
    ) {}

    private static final List<PendingStrike> PENDING = new ArrayList<>();
    private static final StrikeBudgetManager PACKET_BUDGET = new StrikeBudgetManager();

    private LightningServerEngine() {
    }

    public static void onLevelTickPost(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) {
            return;
        }
        long now = level.getGameTime();

        // Execute due strikes whose telegraph warning finished.
        if (!PENDING.isEmpty()) {
            Iterator<PendingStrike> it = PENDING.iterator();
            while (it.hasNext()) {
                PendingStrike pending = it.next();
                if (now >= pending.impactTick()) {
                    it.remove();
                    executeStrike(level, pending, now);
                }
            }
        }

        // Periodic organic storm ground strikes during Supercell Tempest & Ion Storm.
        if (now % 16L == 0L && !level.players().isEmpty()) {
            tickAmbientGameplayStrikes(level, now);
        }
    }

    private static void tickAmbientGameplayStrikes(ServerLevel level, long now) {
        DimensionWeatherState state = WeatherSavedData.get(level).state();
        if (state.getActiveCores().isEmpty()) return;

        Random rng = new Random(now ^ state.getRngSeed());
        for (ServerPlayer player : level.players()) {
            CoreSample sample = DimensionWeatherState.evaluateFromCores(
                    state.getActiveCores(), player.getX(), player.getY(), player.getZ(), now,
                    WeatherServerManager.resolveBiomeCategory(level, player.blockPosition())
            );
            if (!sample.hasActiveStorm() || sample.inEye() || sample.intensity() < 0.40) continue;

            boolean isSupercell = sample.dominantWeather() == WeatherId.SUPERCELL_TEMPEST
                    || "corrosive_tempest".equals(sample.synergyId())
                    || "dry_lightning_haboob".equals(sample.synergyId());
            boolean isIon = sample.dominantWeather() == WeatherId.ION_STORM
                    || "aurora_fracture".equals(sample.synergyId());
            if (!isSupercell && !isIon) continue;

            double chance = (isIon ? 0.24 : 0.17) * sample.intensity();
            if (rng.nextDouble() > chance) continue;

            // Natural scatter across valley — NEVER scripted directly onto player heads.
            double angle = rng.nextDouble() * Math.PI * 2.0;
            double dist = 14.0 + rng.nextDouble() * 96.0;
            int tx = (int) Math.floor(player.getX() + Math.cos(angle) * dist);
            int tz = (int) Math.floor(player.getZ() + Math.sin(angle) * dist);
            if (!level.getChunkSource().hasChunk(tx >> 4, tz >> 4)) continue;

            int ty = level.getChunk(tx >> 4, tz >> 4).getHeight(Heightmap.Types.WORLD_SURFACE, tx & 15, tz & 15);
            boolean rupture = sample.anomalyFactor() >= 0.55;
            boolean invertedPreEcho = rupture && rng.nextDouble() < (isIon ? 0.65 : 0.40);
            BoltStyle style = isIon ? BoltStyle.ION_WEB
                    : (rupture && rng.nextDouble() < 0.28 ? BoltStyle.UPWARD_PILLAR : BoltStyle.GROUND_STRIKE);

            scheduleStrike(level, tx + 0.5, ty, tz + 0.5, style, invertedPreEcho, rupture,
                    GameplayConfig.STRIKE_TELEGRAPH_TICKS.get(), 420.0 + BROADCAST_PADDING, rng.nextLong());
        }
    }

    public static void scheduleStrike(
            ServerLevel level,
            double x,
            double y,
            double z,
            BoltStyle style,
            boolean invertedPreEcho,
            boolean ghostFreeze,
            int leadTicks,
            double broadcastRadius,
            long seed
    ) {
        if (PENDING.size() >= MAX_PENDING_STRIKES) return;
        int clampedLead = Math.max(10, Math.min(60, leadTicks));
        long now = level.getGameTime();

        // Initial rod preview so the ground spark warning shows on the rod if one already guards the area.
        Optional<BlockPos> initialRod = findNearestRod(level, BlockPos.containing(x, y, z));
        BlockPos initial = initialRod.orElse(BlockPos.containing(x, y, z));
        double tx = initial.getX() + 0.5;
        double ty = initial.getY() + (initialRod.isPresent() ? 1.0 : 0.0);
        double tz = initial.getZ() + 0.5;

        PENDING.add(new PendingStrike(
                now + clampedLead, tx, ty, tz, broadcastRadius,
                invertedPreEcho, ghostFreeze, style, seed
        ));

        StrikePayloads.StrikeTelegraphPayload telegraph = new StrikePayloads.StrikeTelegraphPayload(
                tx, ty, tz, clampedLead, invertedPreEcho, style, seed
        );
        broadcastWithin(level, tx, tz, broadcastRadius, now, telegraph, null);
    }

    private static void executeStrike(ServerLevel level, PendingStrike pending, long now) {
        BlockPos basePos = BlockPos.containing(pending.x(), pending.y(), pending.z());
        if (!level.getChunkSource().hasChunk(basePos.getX() >> 4, basePos.getZ() >> 4)) {
            return;
        }

        // Re-check PoiManager right at impact tick: placing a copper rod during the warning literally catches it!
        Optional<BlockPos> rodOpt = findNearestRod(level, basePos);
        boolean rodHit = rodOpt.isPresent();
        BlockPos hitPos = rodOpt.orElse(basePos);
        double hx = hitPos.getX() + 0.5;
        double hy = rodHit ? hitPos.getY() + 1.0 : pending.y();
        double hz = hitPos.getZ() + 0.5;

        // Adaptive storm cloud base so amplified/Terralith peaks never spawn lightning below boots.
        double cloudBaseY = Math.max(192.0, hy + 72.0);
        double maxCeiling = level.getMaxBuildHeight() - 8.0;
        float topOffset = (float) Math.max(48.0, Math.min(maxCeiling - hy, cloudBaseY - hy));

        int lifeTicks = pending.ghostFreeze() ? 28 : 14;
        StrikePayloads.StrikeImpactPayload impact = new StrikePayloads.StrikeImpactPayload(
                hx, hy, hz, topOffset, rodHit, pending.ghostFreeze(), lifeTicks, pending.style(), pending.seed()
        );
        broadcastWithin(level, hx, hz, pending.broadcastRadius(), now, null, impact);

        // Vanilla 1.21.1 rod power pulse (NOTE: rods do NOT oxidize in 1.21.1!).
        if (rodHit) {
            BlockState rodState = level.getBlockState(hitPos);
            if (rodState.getBlock() instanceof LightningRodBlock rodBlock) {
                rodBlock.onLightningStrike(rodState, level, hitPos);
            }
            cleanCopperAround(level, hitPos);
            // Fix vanilla 1.21.1 quirk: grounded stone-mounted rods discharge safely instead of burning adjacent wood!
            return;
        }

        // Copper cleaning + bounded safe fire ignition.
        cleanCopperAround(level, hitPos);
        if (GameplayConfig.ALLOW_TERRAIN_DAMAGE.get() && level.getGameRules().getBoolean(GameRules.RULE_DOFIRETICK)) {
            tryPlaceStrikeFire(level, hitPos);
        }

        // Damage & vanilla mob transformations (never spawning a ticking entity into the level!).
        applyEntityConsequences(level, hx, hy, hz, now, pending.style());
    }

    private static Optional<BlockPos> findNearestRod(ServerLevel level, BlockPos target) {
        return level.getPoiManager().findClosest(
                holder -> holder.is(PoiTypes.LIGHTNING_ROD),
                target,
                ROD_CAPTURE_RADIUS,
                PoiManager.Occupancy.ANY
        );
    }

    private static void cleanCopperAround(ServerLevel level, BlockPos center) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -2; dy <= 1; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (!level.getChunkSource().hasChunk(cursor.getX() >> 4, cursor.getZ() >> 4)) continue;
                    BlockPos immutablePos = cursor.immutable();
                    BlockState state = level.getBlockState(immutablePos);
                    if (state.getBlock() instanceof WeatheringCopper) {
                        WeatheringCopper.getPrevious(state).ifPresent(prev -> level.setBlockAndUpdate(immutablePos, prev));
                    }
                }
            }
        }
    }

    private static void tryPlaceStrikeFire(ServerLevel level, BlockPos hitPos) {
        BlockState below = level.getBlockState(hitPos.below());
        if (below.is(Blocks.WATER) || below.isAir()) return;
        BlockState current = level.getBlockState(hitPos);
        if (current.isAir() && BaseFireBlock.canBePlacedAt(level, hitPos, Direction.UP)) {
            level.setBlockAndUpdate(hitPos, BaseFireBlock.getState(level, hitPos));
        }
    }

    private static void applyEntityConsequences(
            ServerLevel level, double hx, double hy, double hz, long now, BoltStyle style
    ) {
        AABB box = new AABB(hx - 3.0, hy - 3.0, hz - 3.0, hx + 3.0, hy + 4.5, hz + 3.0);
        List<LivingEntity> entities = level.getEntitiesOfClass(LivingEntity.class, box);
        if (entities.isEmpty()) return;
        var damageSource = style == BoltStyle.ION_WEB
                ? level.damageSources().source(ModDamageTypes.ION_ARC)
                : level.damageSources().lightningBolt();

        // Temporary non-world LightningBolt strictly for calling vanilla thunderHit (NEVER added to level!).
        LightningBolt transientBolt = null;
        for (LivingEntity entity : entities) {
            BlockPos eyePos = BlockPos.containing(entity.getX(), entity.getEyeY(), entity.getZ());
            if (ShelterEvaluator.compute(level, eyePos).isDryFromVerticalRain()) continue;
            if (entity instanceof ServerPlayer sp) {
                if (sp.isCreative() || sp.isSpectator() || WeatherServerManager.isInHazardGrace(sp, now)) {
                    continue;
                }
                sp.hurt(damageSource, 7.0f);
                continue;
            }
            if (entity instanceof EnderDragon || entity instanceof WitherBoss || entity instanceof Warden) {
                entity.hurt(damageSource, 4.0f);
                continue;
            }
            if (entity instanceof Creeper || entity instanceof Pig || entity instanceof Villager || entity instanceof MushroomCow) {
                if (transientBolt == null) {
                    transientBolt = EntityType.LIGHTNING_BOLT.create(level);
                    if (transientBolt != null) {
                        transientBolt.setVisualOnly(true);
                        transientBolt.setPos(hx, hy, hz);
                    }
                }
                if (transientBolt != null) {
                    entity.thunderHit(level, transientBolt);
                }
                continue;
            }
            entity.hurt(damageSource, 5.0f);
        }
    }

    private static void broadcastWithin(
            ServerLevel level,
            double x,
            double z,
            double radius,
            long now,
            StrikePayloads.StrikeTelegraphPayload telegraph,
            StrikePayloads.StrikeImpactPayload impact
    ) {
        double rSq = radius * radius;
        for (ServerPlayer player : level.players()) {
            double dx = player.getX() - x;
            double dz = player.getZ() - z;
            if (dx * dx + dz * dz > rSq) continue;
            if (!PACKET_BUDGET.tryConsume(player.getUUID(), now)) continue;
            if (telegraph != null) {
                NetworkBridge.sendStrikeTelegraph(player, telegraph);
            }
            if (impact != null) {
                NetworkBridge.sendStrikeImpact(player, impact);
            }
        }
    }

    public static int pendingCount() {
        return PENDING.size();
    }

    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        PACKET_BUDGET.removePlayer(event.getEntity().getUUID());
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        PENDING.clear();
        PACKET_BUDGET.clear();
    }
}
