package io.github.winteriscomingexe.foliosbrutalweather.core.lightning;

import java.util.Random;

/**
 * Deterministic procedural lightning geometry generator writing directly into flat primitive arrays.
 * Zero Vec3/List allocations per bolt; identical seed yields identical silhouette on every client.
 */
public final class BoltGeometryBuilder {
    private static final float[] HEX_COS = new float[6];
    private static final float[] HEX_SIN = new float[6];

    static {
        for (int i = 0; i < 6; i++) {
            double ang = i * (Math.PI / 3.0);
            HEX_COS[i] = (float) Math.cos(ang);
            HEX_SIN[i] = (float) Math.sin(ang);
        }
    }

    private BoltGeometryBuilder() {
    }

    /**
     * Populates caller-owned flat primitive buffers with segment coordinates relative to anchor (0,0,0).
     *
     * @param style       silhouette style
     * @param seed        shared deterministic seed
     * @param topOffsetY  vertical height above anchor (positive for strikes/pillars)
     * @param distToCam   distance in blocks used for LOD vertex reduction
     * @param startOffset starting write index inside segment arrays
     * @param maxSegments maximum segments allowed in this bolt slot
     * @return number of segments actually written
     */
    public static int build(
            BoltStyle style,
            long seed,
            float topOffsetY,
            float distToCam,
            float[] sx, float[] sy, float[] sz,
            float[] ex, float[] ey, float[] ez,
            byte[] depthArr,
            byte[] chainArr,
            int startOffset,
            int maxSegments
    ) {
        Random rng = new Random(seed ^ (style.ordinal() * 0x9E3779B97F4A7C15L));
        int lod = distToCam < 96.0f ? 2 : (distToCam < 256.0f ? 1 : 0);

        return switch (style) {
            case GROUND_STRIKE -> buildVerticalBolt(
                    rng, topOffsetY, 0.0f, lod, false,
                    sx, sy, sz, ex, ey, ez, depthArr, chainArr, startOffset, maxSegments
            );
            case UPWARD_PILLAR -> buildVerticalBolt(
                    rng, 0.0f, topOffsetY, lod, true,
                    sx, sy, sz, ex, ey, ez, depthArr, chainArr, startOffset, maxSegments
            );
            case CLOUD_SHEET -> buildCloudSheet(
                    rng, lod,
                    sx, sy, sz, ex, ey, ez, depthArr, chainArr, startOffset, maxSegments
            );
            case ION_WEB -> buildHexIonWeb(
                    rng, lod,
                    sx, sy, sz, ex, ey, ez, depthArr, chainArr, startOffset, maxSegments
            );
        };
    }

    private static int buildVerticalBolt(
            Random rng,
            float startY,
            float endY,
            int lod,
            boolean upward,
            float[] sx, float[] sy, float[] sz,
            float[] ex, float[] ey, float[] ez,
            byte[] depthArr,
            byte[] chainArr,
            int base,
            int maxSegs
    ) {
        int written = 0;
        int mainSteps = lod == 2 ? 14 : (lod == 1 ? 10 : 7);
        mainSteps = Math.min(mainSteps, maxSegs);

        float cx = 0.0f;
        float cz = 0.0f;
        float cy = startY;
        float jitterScale = Math.max(2.5f, Math.abs(endY - startY) * 0.045f);

        int chainId = 1;
        for (int i = 1; i <= mainSteps && written < maxSegs; i++) {
            float progress = (float) i / (float) mainSteps;
            float ny = startY + (endY - startY) * progress;
            float tether = 1.0f - progress;
            float nx = (i == mainSteps) ? 0.0f : cx + (rng.nextFloat() * 2.0f - 1.0f) * jitterScale * (0.4f + 0.6f * tether);
            float nz = (i == mainSteps) ? 0.0f : cz + (rng.nextFloat() * 2.0f - 1.0f) * jitterScale * (0.4f + 0.6f * tether);

            int idx = base + written;
            sx[idx] = cx; sy[idx] = cy; sz[idx] = cz;
            ex[idx] = nx; ey[idx] = ny; ez[idx] = nz;
            depthArr[idx] = 0;
            chainArr[idx] = (byte) chainId;
            written++;

            // Fork secondary branches based on LOD ring
            float branchChance = lod == 2 ? 0.45f : (lod == 1 ? 0.28f : 0.14f);
            if (i < mainSteps - 1 && rng.nextFloat() < branchChance && written < maxSegs - 2) {
                chainId = (chainId + 1) & 0x7F;
                if (chainId == 0) chainId = 2;
                int bSteps = lod == 2 ? (3 + rng.nextInt(3)) : (2 + rng.nextInt(2));
                float bx = nx;
                float by = ny;
                float bz = nz;
                float dirX = (rng.nextFloat() * 2.0f - 1.0f) * (jitterScale * 1.4f);
                float dirZ = (rng.nextFloat() * 2.0f - 1.0f) * (jitterScale * 1.4f);
                float dyStep = (endY - startY) / (float) mainSteps * (upward ? 0.85f : 0.72f);

                for (int b = 0; b < bSteps && written < maxSegs; b++) {
                    float nbx = bx + dirX + (rng.nextFloat() * 2.0f - 1.0f) * jitterScale * 0.55f;
                    float nby = by + dyStep * (0.7f + rng.nextFloat() * 0.5f);
                    float nbz = bz + dirZ + (rng.nextFloat() * 2.0f - 1.0f) * jitterScale * 0.55f;
                    int bIdx = base + written;
                    sx[bIdx] = bx; sy[bIdx] = by; sz[bIdx] = bz;
                    ex[bIdx] = nbx; ey[bIdx] = nby; ez[bIdx] = nbz;
                    depthArr[bIdx] = (byte) (b >= 2 ? 2 : 1);
                    chainArr[bIdx] = (byte) chainId;
                    written++;
                    bx = nbx; by = nby; bz = nbz;
                }
                chainId = 1;
            }

            cx = nx; cy = ny; cz = nz;
        }
        return written;
    }

    private static int buildCloudSheet(
            Random rng,
            int lod,
            float[] sx, float[] sy, float[] sz,
            float[] ex, float[] ey, float[] ez,
            byte[] depthArr,
            byte[] chainArr,
            int base,
            int maxSegs
    ) {
        int written = 0;
        int steps = Math.min(lod == 2 ? 12 : (lod == 1 ? 9 : 6), maxSegs);
        float angle = rng.nextFloat() * (float) (Math.PI * 2.0);
        float dxBase = (float) Math.cos(angle);
        float dzBase = (float) Math.sin(angle);
        float perpX = -dzBase;
        float perpZ = dxBase;

        float spanLen = 90.0f + rng.nextFloat() * 140.0f;
        float segLen = spanLen / steps;
        float cx = -dxBase * spanLen * 0.5f;
        float cy = 0.0f;
        float cz = -dzBase * spanLen * 0.5f;

        for (int i = 0; i < steps && written < maxSegs; i++) {
            float jog = (rng.nextFloat() * 2.0f - 1.0f) * 14.0f;
            float nx = cx + dxBase * segLen + perpX * jog;
            float ny = cy + (rng.nextFloat() * 2.0f - 1.0f) * 6.5f;
            float nz = cz + dzBase * segLen + perpZ * jog;

            int idx = base + written;
            sx[idx] = cx; sy[idx] = cy; sz[idx] = cz;
            ex[idx] = nx; ey[idx] = ny; ez[idx] = nz;
            depthArr[idx] = 0;
            chainArr[idx] = 1;
            written++;

            if (lod >= 1 && rng.nextFloat() < 0.35f && written < maxSegs - 1) {
                float sign = rng.nextBoolean() ? 1.0f : -1.0f;
                float bx = nx;
                float by = ny;
                float bz = nz;
                int bCount = lod == 2 ? 3 : 2;
                for (int b = 0; b < bCount && written < maxSegs; b++) {
                    float nbx = bx + dxBase * (segLen * 0.5f) + perpX * (sign * (10.0f + rng.nextFloat() * 12.0f));
                    float nby = by + (rng.nextFloat() * 2.0f - 1.0f) * 5.0f;
                    float nbz = bz + dzBase * (segLen * 0.5f) + perpZ * (sign * (10.0f + rng.nextFloat() * 12.0f));
                    int bIdx = base + written;
                    sx[bIdx] = bx; sy[bIdx] = by; sz[bIdx] = bz;
                    ex[bIdx] = nbx; ey[bIdx] = nby; ez[bIdx] = nbz;
                    depthArr[bIdx] = 1;
                    chainArr[bIdx] = (byte) (2 + b);
                    written++;
                    bx = nbx; by = nby; bz = nbz;
                }
            }
            cx = nx; cy = ny; cz = nz;
        }
        return written;
    }

    /**
     * Fixed 2-level snapped hexagonal sky ceiling web: ~10x fewer vertices than organic recursion
     * while looking unmistakably unnatural during peak Ion Storms.
     */
    private static int buildHexIonWeb(
            Random rng,
            int lod,
            float[] sx, float[] sy, float[] sz,
            float[] ex, float[] ey, float[] ez,
            byte[] depthArr,
            byte[] chainArr,
            int base,
            int maxSegs
    ) {
        int written = 0;
        float rInner = 26.0f + rng.nextFloat() * 18.0f;
        float rOuter = rInner * (1.85f + rng.nextFloat() * 0.45f);
        float yTilt = (rng.nextFloat() * 2.0f - 1.0f) * 8.0f;
        float rot = rng.nextFloat() * (float) (Math.PI * 2.0);
        float cosR = (float) Math.cos(rot);
        float sinR = (float) Math.sin(rot);

        // Ring 1 (6 crisp edges) + spokes to Ring 2
        for (int i = 0; i < 6 && written < maxSegs; i++) {
            int j = (i + 1) % 6;
            float ax = (HEX_COS[i] * cosR - HEX_SIN[i] * sinR) * rInner;
            float az = (HEX_COS[i] * sinR + HEX_SIN[i] * cosR) * rInner;
            float bx = (HEX_COS[j] * cosR - HEX_SIN[j] * sinR) * rInner;
            float bz = (HEX_COS[j] * sinR + HEX_SIN[j] * cosR) * rInner;
            float ay = (i % 2 == 0 ? yTilt : -yTilt) * 0.25f;
            float by = (j % 2 == 0 ? yTilt : -yTilt) * 0.25f;

            int idx = base + written;
            sx[idx] = ax; sy[idx] = ay; sz[idx] = az;
            ex[idx] = bx; ey[idx] = by; ez[idx] = bz;
            depthArr[idx] = 0;
            chainArr[idx] = 1;
            written++;

            if (lod >= 1 && written < maxSegs) {
                float ox = (HEX_COS[i] * cosR - HEX_SIN[i] * sinR) * rOuter + (rng.nextFloat() - 0.5f) * 8.0f;
                float oz = (HEX_COS[i] * sinR + HEX_SIN[i] * cosR) * rOuter + (rng.nextFloat() - 0.5f) * 8.0f;
                float oy = ay + (rng.nextFloat() - 0.5f) * 10.0f;
                int sIdx = base + written;
                sx[sIdx] = ax; sy[sIdx] = ay; sz[sIdx] = az;
                ex[sIdx] = ox; ey[sIdx] = oy; ez[sIdx] = oz;
                depthArr[sIdx] = 1;
                chainArr[sIdx] = (byte) (10 + i);
                written++;
            }
        }

        // Occasional outer bridge fracture on Near LOD
        if (lod >= 2) {
            for (int i = 0; i < 6 && written < maxSegs; i += 2) {
                int j = (i + 1) % 6;
                float ox1 = (HEX_COS[i] * cosR - HEX_SIN[i] * sinR) * rOuter;
                float oz1 = (HEX_COS[i] * sinR + HEX_SIN[i] * cosR) * rOuter;
                float ox2 = (HEX_COS[j] * cosR - HEX_SIN[j] * sinR) * rOuter;
                float oz2 = (HEX_COS[j] * sinR + HEX_SIN[j] * cosR) * rOuter;
                int oIdx = base + written;
                sx[oIdx] = ox1; sy[oIdx] = 0.0f; sz[oIdx] = oz1;
                ex[oIdx] = ox2; ey[oIdx] = yTilt * 0.4f; ez[oIdx] = oz2;
                depthArr[oIdx] = 2;
                chainArr[oIdx] = (byte) (20 + i);
                written++;
            }
        }
        return written;
    }
}
