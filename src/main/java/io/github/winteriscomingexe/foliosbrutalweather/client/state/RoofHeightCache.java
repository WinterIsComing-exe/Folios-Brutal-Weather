package io.github.winteriscomingexe.foliosbrutalweather.client.state;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Arrays;

/**
 * Rolling 64x64 short[] surface-height cache (~8 KB RAM) centered on the camera.
 * Turns hundreds of per-tick particle roof checks into single array lookups.
 */
public final class RoofHeightCache {
    private static final int GRID_SIZE = 64;
    private static final int HALF = GRID_SIZE / 2;
    private static final int TOTAL = GRID_SIZE * GRID_SIZE;
    private static final short UNSET = Short.MIN_VALUE;

    private static final short[] HEIGHTS = new short[TOTAL];
    private static int originX = Integer.MIN_VALUE;
    private static int originZ = Integer.MIN_VALUE;
    private static int refreshCursor = 0;

    static {
        Arrays.fill(HEIGHTS, UNSET);
    }

    private RoofHeightCache() {
    }

    public static void clear() {
        Arrays.fill(HEIGHTS, UNSET);
        originX = Integer.MIN_VALUE;
        originZ = Integer.MIN_VALUE;
        refreshCursor = 0;
    }

    public static void tick(Level level, int camX, int camZ) {
        int newOriginX = camX - HALF;
        int newOriginZ = camZ - HALF;
        if (originX == Integer.MIN_VALUE
                || Math.abs(newOriginX - originX) >= HALF
                || Math.abs(newOriginZ - originZ) >= HALF) {
            clear();
            originX = newOriginX;
            originZ = newOriginZ;
        }

        // Keep 3x3 directly around the camera fresh instantly (breaking a skylight updates right away).
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                refreshColumn(level, camX + dx, camZ + dz);
            }
        }

        // Incrementally refresh 32 rolling columns per tick.
        for (int i = 0; i < 32; i++) {
            int idx = (refreshCursor++) & (TOTAL - 1);
            int lx = idx & (GRID_SIZE - 1);
            int lz = idx >> 6;
            refreshColumn(level, originX + lx, originZ + lz);
        }
    }

    public static int getSurfaceY(Level level, int x, int z) {
        if (originX != Integer.MIN_VALUE) {
            int lx = x - originX;
            int lz = z - originZ;
            if (lx >= 0 && lx < GRID_SIZE && lz >= 0 && lz < GRID_SIZE) {
                short cached = HEIGHTS[(lz << 6) | lx];
                if (cached != UNSET) {
                    return cached;
                }
            }
        }
        return queryAndStore(level, x, z);
    }

    private static void refreshColumn(Level level, int x, int z) {
        if (originX == Integer.MIN_VALUE) return;
        int lx = x - originX;
        int lz = z - originZ;
        if (lx < 0 || lx >= GRID_SIZE || lz < 0 || lz >= GRID_SIZE) return;
        queryAndStore(level, x, z);
    }

    private static int queryAndStore(Level level, int x, int z) {
        int cx = x >> 4;
        int cz = z >> 4;
        if (!level.getChunkSource().hasChunk(cx, cz)) {
            return level.getMaxBuildHeight();
        }
        int y = level.getChunk(cx, cz).getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
        if (originX != Integer.MIN_VALUE) {
            int lx = x - originX;
            int lz = z - originZ;
            if (lx >= 0 && lx < GRID_SIZE && lz >= 0 && lz < GRID_SIZE) {
                HEIGHTS[(lz << 6) | lx] = (short) Math.max(-32000, Math.min(32000, y));
            }
        }
        return y;
    }
}
