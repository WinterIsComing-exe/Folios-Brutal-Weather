package io.github.winteriscomingexe.foliosbrutalweather.client.state;

import io.github.winteriscomingexe.foliosbrutalweather.api.WeatherSnapshot;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.BiomeCategory;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;
import io.github.winteriscomingexe.foliosbrutalweather.core.hazard.ShelterState;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.CoreSample;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.DimensionWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.StormCore;
import io.github.winteriscomingexe.foliosbrutalweather.platform.network.WeatherPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Wait-free client mirror populated strictly from immutable network snapshots.
 * Never touches mutable integrated-server lists directly (eliminates SP race conditions).
 */
public final class ClientWeatherState {
    private static final double MAX_JUMP_RESET_DIST = 64.0;
    private static final TagKey<Block> C_GLASS_BLOCKS =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("c", "glass_blocks"));
    private static final TagKey<Block> C_GLASS_PANES =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("c", "glass_panes"));

    private static boolean debugHudVisible = false;
    private static ResourceKey<Level> lastDimension = null;
    private static double lastCamX = 0.0;
    private static double lastCamZ = 0.0;
    private static boolean hasCamPos = false;

    private static long serverTickAnchor = 0L;
    private static long localTickAtAnchor = 0L;
    private static long activeAccumulatedTicks = 0L;
    private static int currentTier = 0;
    private static boolean inStarterGrace = true;
    private static long calmWindowRemainingTicks = 0L;

    private static final List<StormCore> mirroredCores = new ArrayList<>();
    private static final List<WeatherId> mirroredForecast = new ArrayList<>();

    private static CoreSample currentTarget = CoreSample.CLEAR_CALM;
    private static double smoothIntensity = 0.0;
    private static double smoothAnomaly = 0.0;
    private static double smoothWindX = 0.0;
    private static double smoothWindZ = 0.0;
    private static ShelterState localShelter = ShelterState.EXPOSED;

    private ClientWeatherState() {
    }

    public static void applySnapshot(WeatherPayloads.FullWeatherSnapshotPayload payload) {
        WeatherSnapshot s = payload.snapshot();
        serverTickAnchor = s.serverTick();
        Minecraft mc = Minecraft.getInstance();
        localTickAtAnchor = mc.level != null ? mc.level.getGameTime() : 0L;
        activeAccumulatedTicks = s.activeAccumulatedTicks();
        currentTier = s.currentTier();
        inStarterGrace = s.inStarterGrace();
        calmWindowRemainingTicks = s.calmWindowRemainingTicks();

        mirroredCores.clear();
        mirroredCores.addAll(s.activeCores());
        mirroredForecast.clear();
        mirroredForecast.addAll(s.forecast());
    }

    public static void applyDelta(WeatherPayloads.StormCoreDeltaPayload payload) {
        serverTickAnchor = payload.serverTick();
        Minecraft mc = Minecraft.getInstance();
        localTickAtAnchor = mc.level != null ? mc.level.getGameTime() : 0L;

        if (payload.remove()) {
            mirroredCores.removeIf(c -> c.coreId() == payload.removeCoreId());
            return;
        }
        StormCore incoming = payload.core();
        if (incoming == null) return;
        for (int i = 0; i < mirroredCores.size(); i++) {
            if (mirroredCores.get(i).coreId() == incoming.coreId()) {
                mirroredCores.set(i, incoming);
                return;
            }
        }
        mirroredCores.add(incoming);
    }

    public static void flush() {
        mirroredCores.clear();
        mirroredForecast.clear();
        currentTarget = CoreSample.CLEAR_CALM;
        smoothIntensity = 0.0;
        smoothAnomaly = 0.0;
        smoothWindX = 0.0;
        smoothWindZ = 0.0;
        localShelter = ShelterState.EXPOSED;
        hasCamPos = false;
        lastDimension = null;
        RoofHeightCache.clear();
    }

    public static void onClientTick(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            if (hasCamPos || !mirroredCores.isEmpty()) {
                flush();
            }
            return;
        }
        if (mc.isPaused()) {
            return;
        }

        // Flush ephemeral client state cleanly on dimension transfer or large teleport jumps.
        ResourceKey<Level> dim = mc.level.dimension();
        double camX = mc.gameRenderer.getMainCamera().getPosition().x;
        double camY = mc.gameRenderer.getMainCamera().getPosition().y;
        double camZ = mc.gameRenderer.getMainCamera().getPosition().z;

        if (lastDimension != null && !lastDimension.equals(dim)) {
            flush();
        } else if (hasCamPos && Math.hypot(camX - lastCamX, camZ - lastCamZ) > MAX_JUMP_RESET_DIST) {
            RoofHeightCache.clear();
        }
        lastDimension = dim;
        lastCamX = camX;
        lastCamZ = camZ;
        hasCamPos = true;

        if (dim != Level.OVERWORLD) {
            currentTarget = CoreSample.CLEAR_CALM;
            smoothIntensity *= 0.85;
            smoothAnomaly *= 0.85;
            return;
        }

        long estServerTick = serverTickAnchor + Math.max(0L, mc.level.getGameTime() - localTickAtAnchor);
        mirroredCores.removeIf(core -> core.isExpired(estServerTick));

        BiomeCategory localBiome = resolveClientBiome(mc.level, BlockPos.containing(camX, camY, camZ));
        currentTarget = DimensionWeatherState.evaluateFromCores(mirroredCores, camX, camY, camZ, estServerTick, localBiome);

        // Bounded smooth damping eliminates jarring snaps across biome borders or TPS dips.
        smoothIntensity = approach(smoothIntensity, currentTarget.intensity(), 0.06);
        smoothAnomaly = approach(smoothAnomaly, currentTarget.anomalyFactor(), 0.05);
        smoothWindX = approach(smoothWindX, currentTarget.windX(), 0.08);
        smoothWindZ = approach(smoothWindZ, currentTarget.windZ(), 0.08);

        RoofHeightCache.tick(mc.level, (int) Math.floor(camX), (int) Math.floor(camZ));

        if (mc.level.getGameTime() % 5L == 0L) {
            localShelter = computeLocalShelter(mc, BlockPos.containing(camX, camY, camZ));
        }
    }

    private static ShelterState computeLocalShelter(Minecraft mc, BlockPos camPos) {
        if (mc.player != null && mc.player.isEyeInFluid(FluidTags.WATER)) {
            return ShelterState.SUBMERGED_WATER;
        }
        int roofY = RoofHeightCache.getSurfaceY(mc.level, camPos.getX(), camPos.getZ());
        if (camPos.getY() >= roofY) {
            return ShelterState.EXPOSED;
        }
        if (roofY - camPos.getY() > 28) {
            return ShelterState.DEEP_UNDERGROUND;
        }
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(camPos.getX(), camPos.getY() + 1, camPos.getZ());
        int top = Math.min(roofY - 1, camPos.getY() + 28);
        boolean sawLeaves = false;
        boolean sawGlass = false;
        for (int y = camPos.getY() + 1; y <= top; y++) {
            cursor.setY(y);
            BlockState bs = mc.level.getBlockState(cursor);
            if (bs.isAir()) continue;
            if (bs.is(BlockTags.LEAVES)) {
                sawLeaves = true;
                continue;
            }
            if (bs.is(C_GLASS_BLOCKS) || bs.is(C_GLASS_PANES)) {
                sawGlass = true;
                continue;
            }
            if (bs.blocksMotion()) {
                return ShelterState.ROOFED_SOLID;
            }
        }
        if (sawGlass) return ShelterState.ROOFED_GLASS;
        return sawLeaves ? ShelterState.CANOPY_SOFT : ShelterState.EXPOSED;
    }

    private static BiomeCategory resolveClientBiome(Level level, BlockPos pos) {
        if (!level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) {
            return BiomeCategory.TEMPERATE;
        }
        Holder<Biome> holder = level.getBiome(pos);
        Biome biome = holder.value();
        Biome.Precipitation precip = biome.getPrecipitationAt(pos);
        float temp = biome.getBaseTemperature();
        if (precip == Biome.Precipitation.SNOW || temp <= 0.15f) return BiomeCategory.COLD_SNOWY;
        if (holder.is(BiomeTags.IS_BADLANDS) || holder.is(BiomeTags.IS_SAVANNA) || (precip == Biome.Precipitation.NONE && temp >= 1.2f)) {
            return BiomeCategory.ARID;
        }
        if (holder.is(BiomeTags.IS_JUNGLE) || holder.is(BiomeTags.IS_OCEAN) || holder.is(BiomeTags.IS_RIVER)) {
            return BiomeCategory.WET_LUSH;
        }
        if (temp >= 0.95f && precip == Biome.Precipitation.NONE) return BiomeCategory.VOLCANIC_WARM;
        return BiomeCategory.TEMPERATE;
    }

    private static double approach(double current, double target, double alpha) {
        return current + (target - current) * Math.max(0.0, Math.min(1.0, alpha));
    }

    public static boolean toggleHud() {
        debugHudVisible = !debugHudVisible;
        return debugHudVisible;
    }

    public static boolean isDebugHudVisible() { return debugHudVisible; }
    public static CoreSample currentTarget() { return currentTarget; }
    public static double smoothIntensity() { return smoothIntensity; }
    public static double smoothAnomaly() { return smoothAnomaly; }
    public static double smoothWindX() { return smoothWindX; }
    public static double smoothWindZ() { return smoothWindZ; }
    public static ShelterState localShelter() { return localShelter; }
    public static int currentTier() { return currentTier; }
    public static boolean inStarterGrace() { return inStarterGrace; }
    public static long activeAccumulatedTicks() { return activeAccumulatedTicks; }
    public static long calmWindowRemainingTicks() { return calmWindowRemainingTicks; }
    public static int activeCoreCount() { return mirroredCores.size(); }
    public static List<StormCore> mirroredCoresView() { return List.copyOf(mirroredCores); }
    public static List<WeatherId> mirroredForecastView() { return List.copyOf(mirroredForecast); }
}
