package io.github.winteriscomingexe.foliosbrutalweather.platform.events;

import io.github.winteriscomingexe.foliosbrutalweather.core.hazard.ShelterState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cached O(1) heightmap-backed shelter evaluator with bounded upward scan and instant invalidation.
 * Uses universal c: common tags for modded glass compatibility.
 */
public final class ShelterEvaluator {
    private static final TagKey<Block> C_GLASS_BLOCKS =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("c", "glass_blocks"));
    private static final TagKey<Block> C_GLASS_PANES =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("c", "glass_panes"));

    private record CacheEntry(int bx, int by, int bz, long computedTick, ShelterState state) {}

    private static final Map<UUID, CacheEntry> CACHE = new ConcurrentHashMap<>();
    private static final long MAX_CACHE_AGE_TICKS = 40L;
    private static final int MAX_COVER_SCAN = 32;

    private ShelterEvaluator() {
    }

    public static ShelterState evaluate(ServerLevel level, LivingEntity entity) {
        if (entity.isEyeInFluid(FluidTags.WATER)) {
            return ShelterState.SUBMERGED_WATER;
        }
        BlockPos pos = BlockPos.containing(entity.getX(), entity.getEyeY(), entity.getZ());
        long now = level.getGameTime();
        UUID id = entity.getUUID();
        CacheEntry cached = CACHE.get(id);
        if (cached != null
                && cached.bx() == pos.getX()
                && cached.by() == pos.getY()
                && cached.bz() == pos.getZ()
                && (now - cached.computedTick()) < MAX_CACHE_AGE_TICKS) {
            return cached.state();
        }

        ShelterState computed = compute(level, pos);
        CACHE.put(id, new CacheEntry(pos.getX(), pos.getY(), pos.getZ(), now, computed));
        return computed;
    }

    public static ShelterState compute(ServerLevel level, BlockPos eyePos) {
        int cx = eyePos.getX() >> 4;
        int cz = eyePos.getZ() >> 4;
        if (!level.getChunkSource().hasChunk(cx, cz)) {
            return ShelterState.EXPOSED;
        }

        int surfaceY = level.getChunk(cx, cz).getHeight(
                Heightmap.Types.WORLD_SURFACE, eyePos.getX() & 15, eyePos.getZ() & 15
        );
        // WORLD_SURFACE returns the air Y above the topmost non-air block.
        if (eyePos.getY() >= surfaceY) {
            return ShelterState.EXPOSED;
        }

        int depthAbove = surfaceY - eyePos.getY();
        if (depthAbove > MAX_COVER_SCAN) {
            return ShelterState.DEEP_UNDERGROUND;
        }

        boolean sawGlass = false;
        boolean sawLeaves = false;
        boolean sawSolid = false;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(eyePos.getX(), eyePos.getY() + 1, eyePos.getZ());
        int topCheck = Math.min(surfaceY - 1, eyePos.getY() + MAX_COVER_SCAN);
        for (int y = eyePos.getY() + 1; y <= topCheck; y++) {
            cursor.setY(y);
            BlockState state = level.getBlockState(cursor);
            if (state.isAir()) continue;
            if (state.is(BlockTags.LEAVES)) {
                sawLeaves = true;
                continue;
            }
            if (state.is(C_GLASS_BLOCKS) || state.is(C_GLASS_PANES)) {
                sawGlass = true;
                continue;
            }
            if (state.blocksMotion() || state.isSolidRender(level, cursor)) {
                sawSolid = true;
                break;
            }
        }

        if (!sawSolid) {
            if (sawGlass) return ShelterState.ROOFED_GLASS;
            if (sawLeaves) return ShelterState.CANOPY_SOFT;
            return ShelterState.EXPOSED;
        }

        // Distinguish open porch / cave mouth vs enclosed interior by checking 4 cardinal sky openings.
        int openSides = 0;
        for (int[] dir : new int[][]{{2, 0}, {-2, 0}, {0, 2}, {0, -2}}) {
            int nx = eyePos.getX() + dir[0];
            int nz = eyePos.getZ() + dir[1];
            int ncx = nx >> 4;
            int ncz = nz >> 4;
            if (level.getChunkSource().hasChunk(ncx, ncz)) {
                int ns = level.getChunk(ncx, ncz).getHeight(Heightmap.Types.WORLD_SURFACE, nx & 15, nz & 15);
                if (eyePos.getY() >= ns) {
                    openSides++;
                }
            }
        }

        if (depthAbove >= 10 && openSides == 0) {
            return ShelterState.DEEP_UNDERGROUND;
        }
        if (depthAbove >= 8 && openSides > 0) {
            return ShelterState.CAVE_MOUTH;
        }
        if (openSides >= 3) {
            return ShelterState.OVERHANG_PARTIAL;
        }
        return ShelterState.ROOFED_SOLID;
    }

    public static void invalidateAround(BlockPos pos) {
        if (CACHE.isEmpty()) return;
        int px = pos.getX();
        int py = pos.getY();
        int pz = pos.getZ();
        CACHE.values().removeIf(entry ->
                Math.abs(entry.bx() - px) <= 3
                        && Math.abs(entry.bz() - pz) <= 3
                        && entry.by() <= py + 2
        );
    }

    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        invalidateAround(event.getPos());
    }

    public static void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        invalidateAround(event.getPos());
    }

    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        CACHE.remove(event.getEntity().getUUID());
    }

    public static void clearAll() {
        CACHE.clear();
    }

    public static int cacheSize() {
        return CACHE.size();
    }
}
