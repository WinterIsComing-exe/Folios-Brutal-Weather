package io.github.winteriscomingexe.foliosbrutalweather.platform.weather;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Staggered, short-circuiting heat-source proximity cache.
 * Guarantees Chapter 0 Law 1: lava, fires, campfires & lit furnaces ALWAYS warm you in a Blizzard!
 */
public final class ThermalHeatCache {
    private record Entry(int bx, int by, int bz, long computedTick, boolean nearHeat) {}

    private static final Map<UUID, Entry> CACHE = new ConcurrentHashMap<>();
    private static final long REFRESH_INTERVAL = 18L;

    private ThermalHeatCache() {
    }

    public static boolean isNearHeatSource(ServerLevel level, ServerPlayer player) {
        long now = level.getGameTime();
        BlockPos p = player.blockPosition();
        UUID id = player.getUUID();
        Entry cached = CACHE.get(id);
        if (cached != null
                && Math.abs(cached.bx() - p.getX()) <= 1
                && Math.abs(cached.by() - p.getY()) <= 1
                && Math.abs(cached.bz() - p.getZ()) <= 1
                && (now - cached.computedTick()) < REFRESH_INTERVAL) {
            return cached.nearHeat();
        }

        boolean found = scanCompact(level, p);
        CACHE.put(id, new Entry(p.getX(), p.getY(), p.getZ(), now, found));
        return found;
    }

    private static boolean scanCompact(ServerLevel level, BlockPos center) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        // Fast inner check first, stops immediately on the very first valid heat source found.
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (!level.getChunkSource().hasChunk(cursor.getX() >> 4, cursor.getZ() >> 4)) continue;
                    BlockState state = level.getBlockState(cursor);
                    if (isHeatBlock(state)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public static boolean isHeatBlock(BlockState state) {
        if (state.is(Blocks.LAVA) || state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE) || state.is(Blocks.MAGMA_BLOCK)) {
            return true;
        }
        if (state.getBlock() instanceof CampfireBlock) {
            return state.hasProperty(CampfireBlock.LIT) && state.getValue(CampfireBlock.LIT);
        }
        if (state.getBlock() instanceof AbstractFurnaceBlock) {
            return state.hasProperty(AbstractFurnaceBlock.LIT) && state.getValue(AbstractFurnaceBlock.LIT);
        }
        return false;
    }

    public static void removePlayer(UUID id) {
        CACHE.remove(id);
    }

    public static void clear() {
        CACHE.clear();
    }
}
