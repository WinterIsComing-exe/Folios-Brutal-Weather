package io.github.winteriscomingexe.foliosbrutalweather.client.render.atmosphere;

import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.winteriscomingexe.foliosbrutalweather.client.state.ClientWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.client.state.MediumTimeController;
import io.github.winteriscomingexe.foliosbrutalweather.client.state.RoofHeightCache;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.CoreSample;
import io.github.winteriscomingexe.foliosbrutalweather.core.visual.AtmospherePalette;
import io.github.winteriscomingexe.foliosbrutalweather.platform.config.ClientVisualConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import org.joml.Matrix4f;

import java.util.Random;

/**
 * Strictly 4-vertex QUAD world-anchored wind streaks, RoofHeightCache clipping,
 * DEEP_UNDERGROUND early-exit, auroras, shock-rings, mirages & ghost-blue campfire wisps.
 */
public final class StormVeilRenderer {
    private static final int MAX_STREAKS = 260;
    private static final float[] RX = new float[MAX_STREAKS];
    private static final float[] RY = new float[MAX_STREAKS];
    private static final float[] RZ = new float[MAX_STREAKS];
    private static final float[] SPEED = new float[MAX_STREAKS];
    private static final float[] PHASE = new float[MAX_STREAKS];
    private static final boolean[] SEEDED = new boolean[MAX_STREAKS];

    private static double prevCamX = 0.0;
    private static double prevCamY = 0.0;
    private static double prevCamZ = 0.0;
    private static boolean hasPrevCam = false;

    private static float shockRingAge = -1.0f;
    private static boolean wasSuspended = false;
    private static boolean particleRainChecked = false;
    private static boolean particleRainLoaded = false;
    private static final Random RNG = new Random(0xC1A0B0L);

    private StormVeilRenderer() {
    }

    public static void reset() {
        for (int i = 0; i < MAX_STREAKS; i++) {
            SEEDED[i] = false;
        }
        hasPrevCam = false;
        shockRingAge = -1.0f;
        wasSuspended = false;
    }

    public static void tickClientParticles(Minecraft mc) {
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        if (ClientWeatherState.localShelter().isDeepIndoor()) return;
        CoreSample sample = ClientWeatherState.currentTarget();

        boolean suspended = MediumTimeController.isSuspended();
        if (suspended && !wasSuspended) {
            shockRingAge = 0.0f;
        }
        wasSuspended = suspended;

        if (sample.dominantWeather() == WeatherId.WHITEOUT_BLIZZARD
                && sample.anomalyFactor() >= 0.65
                && mc.level.getGameTime() % 3L == 0L) {
            BlockPos p = mc.player.blockPosition();
            for (int i = 0; i < 4; i++) {
                int x = p.getX() + RNG.nextInt(17) - 8;
                int y = p.getY() + RNG.nextInt(7) - 3;
                int z = p.getZ() + RNG.nextInt(17) - 8;
                BlockPos pos = new BlockPos(x, y, z);
                BlockState bs = mc.level.getBlockState(pos);
                if (bs.is(Blocks.CAMPFIRE) && bs.hasProperty(CampfireBlock.LIT) && bs.getValue(CampfireBlock.LIT)) {
                    mc.level.addParticle(
                            ParticleTypes.SOUL_FIRE_FLAME,
                            x + 0.3 + RNG.nextDouble() * 0.4,
                            y + 0.55,
                            z + 0.3 + RNG.nextDouble() * 0.4,
                            ClientWeatherState.smoothWindX() * 0.06, 0.05, ClientWeatherState.smoothWindZ() * 0.06
                    );
                }
            }
        }
    }

    public static void renderTranslucentInBatch(
            VertexConsumer vc,
            Matrix4f mat,
            Vec3 cam,
            CoreSample sample,
            float dtTicks
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || ClientWeatherState.localShelter().isDeepIndoor()) {
            hasPrevCam = false;
            return;
        }
        double intensity = ClientWeatherState.smoothIntensity();
        if (!sample.hasActiveStorm() || intensity <= 0.05 || sample.dominantWeather() == WeatherId.CLEAR) {
            hasPrevCam = false;
            return;
        }

        if (ClientVisualConfig.YIELD_TO_PARTICLE_RAIN.get()
                && isParticleRainLoaded()
                && sample.dominantWeather() == WeatherId.HEAVY_DOWNPOUR) {
            hasPrevCam = false;
            return;
        }
        renderWindAngledStreaks(vc, mat, mc, cam, sample, intensity, dtTicks);
    }

    public static void renderAdditiveInBatch(
            VertexConsumer vc,
            Matrix4f mat,
            Vec3 cam,
            CoreSample sample,
            float dtTicks
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || ClientWeatherState.localShelter().isDeepIndoor()) return;

        if (sample.dominantWeather() == WeatherId.CLEAR) {
            renderAridMirageIfEligible(vc, mat, mc, cam);
            return;
        }

        double intensity = ClientWeatherState.smoothIntensity();
        if (!sample.hasActiveStorm() || intensity <= 0.05) return;

        if ((sample.dominantWeather() == WeatherId.WHITEOUT_BLIZZARD && (sample.signatureMoment() || sample.anomalyFactor() >= 0.72))
                || (sample.dominantWeather() == WeatherId.ION_STORM && sample.anomalyFactor() >= 0.48)
                || "aurora_fracture".equals(sample.synergyId())) {
            renderAuroraRibbon(vc, mat, mc.level.getGameTime(), sample, intensity);
        }

        if (shockRingAge >= 0.0f) {
            shockRingAge += dtTicks;
            if (shockRingAge > 32.0f) {
                shockRingAge = -1.0f;
            } else {
                renderShockRing(vc, mat, shockRingAge / 32.0f);
            }
        }
    }

    private static void renderWindAngledStreaks(
            VertexConsumer vc,
            Matrix4f mat,
            Minecraft mc,
            Vec3 cam,
            CoreSample sample,
            double intensity,
            float dtTicks
    ) {
        float dCamX = 0.0f;
        float dCamY = 0.0f;
        float dCamZ = 0.0f;
        if (hasPrevCam) {
            double rawDx = cam.x - prevCamX;
            double rawDy = cam.y - prevCamY;
            double rawDz = cam.z - prevCamZ;
            if (Math.abs(rawDx) < 32.0 && Math.abs(rawDy) < 32.0 && Math.abs(rawDz) < 32.0) {
                dCamX = (float) rawDx;
                dCamY = (float) rawDy;
                dCamZ = (float) rawDz;
            }
        }
        prevCamX = cam.x;
        prevCamY = cam.y;
        prevCamZ = cam.z;
        hasPrevCam = true;

        int presetCap = switch (ClientVisualConfig.QUALITY_PRESET.get()) {
            case POTATO -> 70;
            case BALANCED -> 140;
            case CINEMATIC -> 210;
            case CHAOS -> MAX_STREAKS;
        };
        int count = Math.min(MAX_STREAKS, Math.max(12, (int) Math.round(presetCap * intensity)));
        if (sample.inEye()) count = Math.max(8, count / 5);

        WeatherId w = sample.dominantWeather();
        AtmospherePalette.Palette pal = AtmospherePalette.forWeather(w);
        float timeScale = (float) MediumTimeController.currentScale();
        boolean suspended = MediumTimeController.isSuspended();
        float windX = (float) ClientWeatherState.smoothWindX();
        float windZ = (float) ClientWeatherState.smoothWindZ();
        boolean risingAnomaly = (w == WeatherId.ASHFALL_EMBER || w == WeatherId.SANDSTORM_HABOOB)
                && sample.anomalyFactor() >= 0.68;

        float baseFall = switch (w) {
            case HAILSTORM -> -1.45f;
            case HEAVY_DOWNPOUR, SUPERCELL_TEMPEST, ACID_SQUALL -> -1.10f;
            case WHITEOUT_BLIZZARD -> -0.26f;
            case ASHFALL_EMBER -> risingAnomaly ? 0.34f : -0.14f;
            case SANDSTORM_HABOOB -> risingAnomaly ? 0.22f : -0.05f;
            case ION_STORM -> 0.08f;
            default -> -0.60f;
        };

        float streakLen = switch (w) {
            case HEAVY_DOWNPOUR, SUPERCELL_TEMPEST, ACID_SQUALL -> 1.45f;
            case HAILSTORM -> 0.55f;
            case WHITEOUT_BLIZZARD, SANDSTORM_HABOOB -> 0.85f;
            default -> 0.42f;
        };
        float halfW = (w == WeatherId.HAILSTORM) ? 0.09f
                : ((w == WeatherId.WHITEOUT_BLIZZARD || w == WeatherId.SANDSTORM_HABOOB) ? 0.085f : 0.032f);
        float radius = ClientVisualConfig.QUALITY_PRESET.get() == ClientVisualConfig.QualityPreset.POTATO
                ? 12.0f : 18.0f;
        float span = radius * 2.0f;

        int r = Math.round(pal.streakR() * 255.0f);
        int g = Math.round(pal.streakG() * 255.0f);
        int b = Math.round(pal.streakB() * 255.0f);
        int baseAlpha = Math.round(pal.streakAlpha() * (float) Math.min(1.0, intensity) * 210.0f);
        long ticks = mc.level.getGameTime();

        for (int i = 0; i < count; i++) {
            if (!SEEDED[i]) {
                SEEDED[i] = true;
                RX[i] = (RNG.nextFloat() * 2.0f - 1.0f) * radius;
                RY[i] = RNG.nextFloat() * 20.0f - 6.0f;
                RZ[i] = (RNG.nextFloat() * 2.0f - 1.0f) * radius;
                SPEED[i] = 0.78f + RNG.nextFloat() * 0.48f;
                PHASE[i] = RNG.nextFloat() * 6.28f;
            }

            RX[i] -= dCamX;
            RY[i] -= dCamY;
            RZ[i] -= dCamZ;

            if (!mc.isPaused()) {
                float step = dtTicks * timeScale * SPEED[i];
                RX[i] += windX * step;
                RY[i] += baseFall * step;
                RZ[i] += windZ * step;
            }

            while (RX[i] > radius) RX[i] -= span;
            while (RX[i] < -radius) RX[i] += span;
            while (RZ[i] > radius) RZ[i] -= span;
            while (RZ[i] < -radius) RZ[i] += span;
            while (RY[i] < -7.0f) RY[i] += 21.0f;
            while (RY[i] > 14.0f) RY[i] -= 21.0f;

            int wx = (int) Math.floor(cam.x + RX[i]);
            int wy = (int) Math.floor(cam.y + RY[i]);
            int wz = (int) Math.floor(cam.z + RZ[i]);
            if (wy < RoofHeightCache.getSurfaceY(mc.level, wx, wz)) {
                continue;
            }

            float jitterY = suspended ? (float) Math.sin(ticks * 0.9f + PHASE[i]) * 0.025f : 0.0f;
            float x0 = RX[i];
            float y0 = RY[i] + jitterY;
            float z0 = RZ[i];
            float x1 = x0 - windX * streakLen * 0.55f;
            float y1 = y0 - baseFall * streakLen;
            float z1 = z0 - windZ * streakLen * 0.55f;

            float distSq = x0 * x0 + z0 * z0;
            if (distSq < 1.8f) continue;
            float edgeFade = Math.max(0.0f, 1.0f - (float) Math.sqrt(distSq) / radius);
            int a = Math.round(baseAlpha * (0.35f + 0.65f * edgeFade));
            if (a < 8) continue;

            float lenH = (float) Math.sqrt(distSq);
            float sx = (-z0 / lenH) * halfW;
            float sz = (x0 / lenH) * halfW;

            vc.addVertex(mat, x0 - sx, y0, z0 - sz).setColor(r, g, b, a);
            vc.addVertex(mat, x0 + sx, y0, z0 + sz).setColor(r, g, b, a);
            vc.addVertex(mat, x1 + sx, y1, z1 + sz).setColor(r, g, b, a);
            vc.addVertex(mat, x1 - sx, y1, z1 - sz).setColor(r, g, b, a);
        }
    }

    private static void renderAuroraRibbon(VertexConsumer vc, Matrix4f mat, long ticks, CoreSample sample, double intensity) {
        boolean isIon = sample.dominantWeather() == WeatherId.ION_STORM;
        int r = isIon ? 96 : 110;
        int g = isIon ? 210 : 240;
        int b = isIon ? 255 : 215;
        int peakA = Math.round((float) (88.0 * Math.min(1.0, intensity)));
        int segs = 16;
        float radius = 165.0f;
        float yBase = 95.0f;
        float waveShift = ticks * 0.015f;

        for (int i = 0; i < segs; i++) {
            float t0 = (float) i / segs;
            float t1 = (float) (i + 1) / segs;
            float ang0 = -1.2f + t0 * 2.4f;
            float ang1 = -1.2f + t1 * 2.4f;
            float x0 = (float) Math.cos(ang0) * radius;
            float z0 = (float) Math.sin(ang0) * radius + (float) Math.sin(waveShift + t0 * 4.0f) * 14.0f;
            float x1 = (float) Math.cos(ang1) * radius;
            float z1 = (float) Math.sin(ang1) * radius + (float) Math.sin(waveShift + t1 * 4.0f) * 14.0f;
            float h0 = 36.0f + (float) Math.sin(waveShift * 1.4f + t0 * 6.0f) * 12.0f;
            float h1 = 36.0f + (float) Math.sin(waveShift * 1.4f + t1 * 6.0f) * 12.0f;
            int a0 = Math.round(peakA * (float) Math.sin(t0 * Math.PI));
            int a1 = Math.round(peakA * (float) Math.sin(t1 * Math.PI));

            vc.addVertex(mat, x0, yBase, z0).setColor(r, g, b, a0);
            vc.addVertex(mat, x1, yBase, z1).setColor(r, g, b, a1);
            vc.addVertex(mat, x1, yBase + h1, z1).setColor(168, 120, 255, 0);
            vc.addVertex(mat, x0, yBase + h0, z0).setColor(168, 120, 255, 0);
        }
    }

    private static void renderShockRing(VertexConsumer vc, Matrix4f mat, float t) {
        float rad = 18.0f + t * 140.0f;
        float thick = 1.6f * (1.0f - t * 0.5f);
        int a = Math.round((1.0f - t) * 140.0f);
        int sides = 24;
        for (int i = 0; i < sides; i++) {
            double a0 = (Math.PI * 2.0) * (i / (double) sides);
            double a1 = (Math.PI * 2.0) * ((i + 1) / (double) sides);
            float c0 = (float) Math.cos(a0);
            float s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1);
            float s1 = (float) Math.sin(a1);
            float y = 26.0f;
            vc.addVertex(mat, c0 * rad, y, s0 * rad).setColor(190, 240, 255, a);
            vc.addVertex(mat, c0 * (rad + thick), y, s0 * (rad + thick)).setColor(190, 240, 255, a);
            vc.addVertex(mat, c1 * (rad + thick), y, s1 * (rad + thick)).setColor(190, 240, 255, a);
            vc.addVertex(mat, c1 * rad, y, s1 * rad).setColor(190, 240, 255, a);
        }
    }

    private static void renderAridMirageIfEligible(VertexConsumer vc, Matrix4f mat, Minecraft mc, Vec3 cam) {
        long dayTime = mc.level.getDayTime() % 24000L;
        if (dayTime < 3500L || dayTime > 8500L) return;
        BlockPos pos = BlockPos.containing(cam);
        if (!mc.level.getBiome(pos).is(BiomeTags.IS_BADLANDS)
                && mc.level.getBiome(pos).value().getBaseTemperature() < 1.5f) {
            return;
        }
        float pulse = (float) (0.5 + 0.5 * Math.sin(mc.level.getGameTime() * 0.04));
        int a = Math.round(32.0f + pulse * 24.0f);
        for (int i = 0; i < 3; i++) {
            float ang = (float) (i * 0.55 - 0.55);
            float dist = 98.0f + i * 8.0f;
            float cx = (float) Math.cos(ang) * dist;
            float cz = (float) Math.sin(ang) * dist;
            float w = 14.0f;
            vc.addVertex(mat, cx - w, 2.0f, cz).setColor(195, 228, 245, a);
            vc.addVertex(mat, cx + w, 2.0f, cz).setColor(195, 228, 245, a);
            vc.addVertex(mat, cx + w, 6.2f, cz).setColor(255, 232, 185, 0);
            vc.addVertex(mat, cx - w, 6.2f, cz).setColor(255, 232, 185, 0);
        }
    }

    private static boolean isParticleRainLoaded() {
        if (!particleRainChecked) {
            particleRainChecked = true;
            particleRainLoaded = ModList.get().isLoaded("particlerain");
        }
        return particleRainLoaded;
    }
}
