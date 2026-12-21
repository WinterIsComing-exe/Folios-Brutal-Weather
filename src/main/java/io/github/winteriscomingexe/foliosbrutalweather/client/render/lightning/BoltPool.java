package io.github.winteriscomingexe.foliosbrutalweather.client.render.lightning;

import io.github.winteriscomingexe.foliosbrutalweather.core.lightning.BoltGeometryBuilder;
import io.github.winteriscomingexe.foliosbrutalweather.core.lightning.BoltStyle;
import io.github.winteriscomingexe.foliosbrutalweather.platform.config.ClientVisualConfig;

/**
 * Zero-allocation primitive ring buffer for up to 80 simultaneous lightning bolts.
 * Uses double world anchors + float local segment offsets (half the RAM, zero Far-Lands jitter!).
 */
public final class BoltPool {
    public static final int MAX_BOLTS = 80;
    public static final int MAX_SEGMENTS_PER_BOLT = 64;
    private static final int TOTAL_SEGMENTS = MAX_BOLTS * MAX_SEGMENTS_PER_BOLT;

    public static final int MAX_TELEGRAPHS = 24;
    public static final int MAX_GLOW_DISCS = 24;

    // Bolt metadata (primitive SoA layout)
    static final boolean[] ACTIVE = new boolean[MAX_BOLTS];
    static final double[] ANCHOR_X = new double[MAX_BOLTS];
    static final double[] ANCHOR_Y = new double[MAX_BOLTS];
    static final double[] ANCHOR_Z = new double[MAX_BOLTS];
    static final float[] AGE_TICKS = new float[MAX_BOLTS];
    static final float[] LIFE_TICKS = new float[MAX_BOLTS];
    static final int[] SEG_COUNT = new int[MAX_BOLTS];
    static final boolean[] GHOST_FREEZE = new boolean[MAX_BOLTS];
    static final int[] CORE_RGB = new int[MAX_BOLTS];
    static final int[] HALO_RGB = new int[MAX_BOLTS];
    static final float[] WIDTH_SCALE = new float[MAX_BOLTS];

    // Pre-allocated flat segment slab
    static final float[] SEG_SX = new float[TOTAL_SEGMENTS];
    static final float[] SEG_SY = new float[TOTAL_SEGMENTS];
    static final float[] SEG_SZ = new float[TOTAL_SEGMENTS];
    static final float[] SEG_EX = new float[TOTAL_SEGMENTS];
    static final float[] SEG_EY = new float[TOTAL_SEGMENTS];
    static final float[] SEG_EZ = new float[TOTAL_SEGMENTS];
    static final byte[] SEG_DEPTH = new byte[TOTAL_SEGMENTS];
    static final byte[] SEG_CHAIN = new byte[TOTAL_SEGMENTS];

    // Active ground-telegraph spark rings
    static final boolean[] TEL_ACTIVE = new boolean[MAX_TELEGRAPHS];
    static final double[] TEL_X = new double[MAX_TELEGRAPHS];
    static final double[] TEL_Y = new double[MAX_TELEGRAPHS];
    static final double[] TEL_Z = new double[MAX_TELEGRAPHS];
    static final float[] TEL_AGE = new float[MAX_TELEGRAPHS];
    static final float[] TEL_LIFE = new float[MAX_TELEGRAPHS];
    static final int[] TEL_RGB = new int[MAX_TELEGRAPHS];

    // Fake ground-bounce illumination discs (zero chunk-light rebuilds!)
    static final boolean[] DISC_ACTIVE = new boolean[MAX_GLOW_DISCS];
    static final double[] DISC_X = new double[MAX_GLOW_DISCS];
    static final double[] DISC_Y = new double[MAX_GLOW_DISCS];
    static final double[] DISC_Z = new double[MAX_GLOW_DISCS];
    static final float[] DISC_AGE = new float[MAX_GLOW_DISCS];
    static final float[] DISC_LIFE = new float[MAX_GLOW_DISCS];
    static final int[] DISC_RGB = new int[MAX_GLOW_DISCS];

    private static int nextBoltCursor = 0;
    private static int nextTelCursor = 0;
    private static int nextDiscCursor = 0;
    private static int activeBoltCount = 0;
    private static float throttleFactor = 1.0f;

    private BoltPool() {
    }

    public static void warmUp() {
        // Touch primitive slabs once at startup so first real strike incurs zero allocation hitch.
        reset();
    }

    public static void reset() {
        for (int i = 0; i < MAX_BOLTS; i++) ACTIVE[i] = false;
        for (int i = 0; i < MAX_TELEGRAPHS; i++) TEL_ACTIVE[i] = false;
        for (int i = 0; i < MAX_GLOW_DISCS; i++) DISC_ACTIVE[i] = false;
        activeBoltCount = 0;
        nextBoltCursor = 0;
        nextTelCursor = 0;
        nextDiscCursor = 0;
        throttleFactor = 1.0f;
    }

    public static int maxBoltsForPreset() {
        int base = switch (ClientVisualConfig.QUALITY_PRESET.get()) {
            case POTATO -> 12;
            case BALANCED -> 28;
            case CINEMATIC -> 48;
            case CHAOS -> 80;
        };
        return Math.max(4, Math.round(base * throttleFactor));
    }

    public static float haloWidthMultiplier() {
        return switch (ClientVisualConfig.QUALITY_PRESET.get()) {
            case POTATO -> 1.6f;
            case BALANCED -> 2.4f;
            case CINEMATIC -> 3.0f;
            case CHAOS -> 3.5f;
        } * throttleFactor;
    }

    public static void updateAutoThrottle(float frameMs) {
        ClientVisualConfig.QualityPreset preset = ClientVisualConfig.QUALITY_PRESET.get();
        if (preset == ClientVisualConfig.QualityPreset.CHAOS) {
            throttleFactor = 1.0f;
            return;
        }
        float budget = preset == ClientVisualConfig.QualityPreset.POTATO ? 22.0f : 30.0f;
        if (frameMs > budget) {
            throttleFactor = Math.max(0.45f, throttleFactor - 0.04f);
        } else if (frameMs < budget * 0.72f) {
            throttleFactor = Math.min(1.0f, throttleFactor + 0.02f);
        }
    }

    public static void spawnBolt(
            BoltStyle style,
            double ax, double ay, double az,
            float topOffsetY,
            float distToCam,
            int lifeTicks,
            boolean ghostFreeze,
            int coreRgb,
            int haloRgb,
            float widthScale,
            long seed,
            boolean priorityGameplay
    ) {
        if (!priorityGameplay && activeBoltCount >= maxBoltsForPreset()) {
            return;
        }

        int slot = nextBoltCursor;
        nextBoltCursor = (nextBoltCursor + 1) % MAX_BOLTS;

        boolean wasActive = ACTIVE[slot];
        int base = slot * MAX_SEGMENTS_PER_BOLT;
        int written = BoltGeometryBuilder.build(
                style, seed, topOffsetY, distToCam,
                SEG_SX, SEG_SY, SEG_SZ, SEG_EX, SEG_EY, SEG_EZ,
                SEG_DEPTH, SEG_CHAIN, base, MAX_SEGMENTS_PER_BOLT
        );

        ACTIVE[slot] = written > 0;
        ANCHOR_X[slot] = ax;
        ANCHOR_Y[slot] = ay;
        ANCHOR_Z[slot] = az;
        AGE_TICKS[slot] = 0.0f;
        LIFE_TICKS[slot] = Math.max(6.0f, lifeTicks);
        SEG_COUNT[slot] = written;
        GHOST_FREEZE[slot] = ghostFreeze;
        CORE_RGB[slot] = coreRgb & 0xFFFFFF;
        HALO_RGB[slot] = haloRgb & 0xFFFFFF;
        WIDTH_SCALE[slot] = Math.max(0.35f, widthScale);

        if (!wasActive && ACTIVE[slot]) activeBoltCount++;
        if (wasActive && !ACTIVE[slot]) activeBoltCount--;
    }

    public static void spawnTelegraph(double x, double y, double z, int leadTicks, int rgb) {
        int slot = nextTelCursor;
        nextTelCursor = (nextTelCursor + 1) % MAX_TELEGRAPHS;
        TEL_ACTIVE[slot] = true;
        TEL_X[slot] = x;
        TEL_Y[slot] = y;
        TEL_Z[slot] = z;
        TEL_AGE[slot] = 0.0f;
        TEL_LIFE[slot] = Math.max(8.0f, leadTicks);
        TEL_RGB[slot] = rgb & 0xFFFFFF;
    }

    public static void spawnGroundGlow(double x, double y, double z, int lifeTicks, int rgb) {
        int slot = nextDiscCursor;
        nextDiscCursor = (nextDiscCursor + 1) % MAX_GLOW_DISCS;
        DISC_ACTIVE[slot] = true;
        DISC_X[slot] = x;
        DISC_Y[slot] = y;
        DISC_Z[slot] = z;
        DISC_AGE[slot] = 0.0f;
        DISC_LIFE[slot] = Math.max(3.0f, lifeTicks);
        DISC_RGB[slot] = rgb & 0xFFFFFF;
    }

    public static void advance(float dtTicks) {
        float clamped = Math.max(0.0f, Math.min(2.5f, dtTicks));
        int count = 0;
        for (int i = 0; i < MAX_BOLTS; i++) {
            if (!ACTIVE[i]) continue;
            AGE_TICKS[i] += clamped;
            if (AGE_TICKS[i] >= LIFE_TICKS[i]) {
                ACTIVE[i] = false;
            } else {
                count++;
            }
        }
        activeBoltCount = count;

        for (int i = 0; i < MAX_TELEGRAPHS; i++) {
            if (!TEL_ACTIVE[i]) continue;
            TEL_AGE[i] += clamped;
            if (TEL_AGE[i] >= TEL_LIFE[i]) TEL_ACTIVE[i] = false;
        }

        for (int i = 0; i < MAX_GLOW_DISCS; i++) {
            if (!DISC_ACTIVE[i]) continue;
            DISC_AGE[i] += clamped;
            if (DISC_AGE[i] >= DISC_LIFE[i]) DISC_ACTIVE[i] = false;
        }
    }

    public static int activeBoltCount() {
        return activeBoltCount;
    }

    public static float throttleFactor() {
        return throttleFactor;
    }
}
