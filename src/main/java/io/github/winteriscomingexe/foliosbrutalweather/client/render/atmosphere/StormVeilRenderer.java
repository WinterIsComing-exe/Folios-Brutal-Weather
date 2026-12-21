package io.github.winteriscomingexe.foliosbrutalweather.client.render.atmosphere;

import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.StormRenderTypes;
import io.github.winteriscomingexe.foliosbrutalweather.client.state.ClientWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.client.state.MediumTimeController;
import io.github.winteriscomingexe.foliosbrutalweather.client.state.RoofHeightCache;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.CoreSample;
import io.github.winteriscomingexe.foliosbrutalweather.core.visual.AtmospherePalette;
import io.github.winteriscomingexe.foliosbrutalweather.platform.config.ClientVisualConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Random;

/**
 * Camera-relative weather streaks and low-density signature sky effects.
 */
public final class StormVeilRenderer {
    private static final int MAX_STREAKS = 180;
    private static final float[] X = new float[MAX_STREAKS];
    private static final float[] Y = new float[MAX_STREAKS];
    private static final float[] Z = new float[MAX_STREAKS];
    private static final float[] SPEED = new float[MAX_STREAKS];
    private static final float[] PHASE = new float[MAX_STREAKS];
    private static final boolean[] SEEDED = new boolean[MAX_STREAKS];
    private static final Random RNG = new Random(0xC1A0B0L);

    private static double lastCamX;
    private static double lastCamY;
    private static double lastCamZ;
    private static boolean hasCamera;
    private static boolean wasSuspended;
    private static long freezeStartTick = -1L;
    private static long lastGhostWispTick = -1L;

    private StormVeilRenderer() {
    }

    public static void reset() {
        for (int i = 0; i < MAX_STREAKS; i++) {
            SEEDED[i] = false;
        }
        hasCamera = false;
        wasSuspended = false;
        freezeStartTick = -1L;
        lastGhostWispTick = -1L;
    }

    public static void tickClientParticles(Minecraft mc) {
        if (mc.level == null || mc.player == null || mc.isPaused()) return;

        CoreSample sample = ClientWeatherState.currentTarget();
        boolean suspended = MediumTimeController.isSuspended();
        long now = mc.level.getGameTime();
        if (suspended && !wasSuspended) {
            freezeStartTick = now;
        }
        if (!suspended && wasSuspended) {
            freezeStartTick = -1L;
        }
        wasSuspended = suspended;

        if (ClientWeatherState.localShelter().isDeepIndoor()) {
            hasCamera = false;
            return;
        }

        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        float dx = 0.0f;
        float dy = 0.0f;
        float dz = 0.0f;
        if (hasCamera) {
            double rawDx = camera.x - lastCamX;
            double rawDy = camera.y - lastCamY;
            double rawDz = camera.z - lastCamZ;
            if (Math.abs(rawDx) < 32.0 && Math.abs(rawDy) < 32.0 && Math.abs(rawDz) < 32.0) {
                dx = (float) rawDx;
                dy = (float) rawDy;
                dz = (float) rawDz;
            } else {
                for (int i = 0; i < MAX_STREAKS; i++) SEEDED[i] = false;
            }
        }
        lastCamX = camera.x;
        lastCamY = camera.y;
        lastCamZ = camera.z;
        hasCamera = true;

        if (sample.hasActiveStorm() && sample.dominantWeather() != WeatherId.CLEAR) {
            tickStreaks(mc, sample, dx, dy, dz, suspended);
        }

        if (sample.dominantWeather() == WeatherId.WHITEOUT_BLIZZARD
                && sample.anomalyFactor() >= 0.65
                && now - lastGhostWispTick >= 3L) {
            lastGhostWispTick = now;
            spawnGhostCampfireWisps(mc);
        }
    }

    public static void render(
            MultiBufferSource.BufferSource buffers,
            Matrix4f matrix,
            Vec3 camera,
            CoreSample sample,
            boolean safePipeline
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || ClientWeatherState.localShelter().isDeepIndoor() || safePipeline) return;

        boolean activeStorm = sample.hasActiveStorm() && sample.dominantWeather() != WeatherId.CLEAR;
        if (activeStorm && ClientWeatherState.smoothIntensity() > 0.05
                && !(ClientVisualConfig.YIELD_TO_PARTICLE_RAIN.get()
                && sample.dominantWeather() == WeatherId.HEAVY_DOWNPOUR)) {
            VertexConsumer translucent = buffers.getBuffer(StormRenderTypes.STORM_TRANSLUCENT);
            renderWindStreaks(translucent, matrix, mc, camera, sample);
        }

        VertexConsumer glow = buffers.getBuffer(RenderType.lightning());
        if (activeStorm && ClientWeatherState.smoothIntensity() > 0.05) {
            if ((sample.dominantWeather() == WeatherId.WHITEOUT_BLIZZARD
                    && (sample.signatureMoment() || sample.anomalyFactor() >= 0.65))
                    || (sample.dominantWeather() == WeatherId.ION_STORM && sample.anomalyFactor() >= 0.48)
                    || "aurora_fracture".equals(sample.synergyId())) {
                renderAurora(glow, matrix, mc.level.getGameTime(), camera, sample);
            }
        } else if (sample.dominantWeather() == WeatherId.CLEAR) {
            renderMirage(glow, matrix, mc, camera);
        }

        if (freezeStartTick >= 0L) {
            long age = mc.level.getGameTime() - freezeStartTick;
            if (age <= 32L) {
                renderFreezeRing(glow, matrix, camera, age / 32.0f);
            } else {
                freezeStartTick = -1L;
            }
        }
    }

    private static void tickStreaks(Minecraft mc, CoreSample sample, float dx, float dy, float dz, boolean suspended) {
        int count = switch (ClientVisualConfig.QUALITY_PRESET.get()) {
            case POTATO -> 54;
            case BALANCED -> 96;
            case CINEMATIC -> 144;
            case CHAOS -> MAX_STREAKS;
        };
        if (sample.inEye()) count = Math.max(12, count / 5);

        float radius = ClientVisualConfig.QUALITY_PRESET.get() == ClientVisualConfig.QualityPreset.POTATO
                ? 12.0f : 18.0f;
        float windX = (float) ClientWeatherState.smoothWindX();
        float windZ = (float) ClientWeatherState.smoothWindZ();
        float fall = switch (sample.dominantWeather()) {
            case HAILSTORM -> -1.45f;
            case HEAVY_DOWNPOUR, SUPERCELL_TEMPEST, ACID_SQUALL -> -1.1f;
            case WHITEOUT_BLIZZARD -> -0.26f;
            case ASHFALL_EMBER -> sample.anomalyFactor() >= 0.68 ? 0.34f : -0.14f;
            case SANDSTORM_HABOOB -> sample.anomalyFactor() >= 0.68 ? 0.22f : -0.05f;
            case ION_STORM -> 0.08f;
            default -> -0.6f;
        };
        float timeScale = (float) MediumTimeController.currentScale();

        for (int i = 0; i < count; i++) {
            if (!SEEDED[i]) {
                SEEDED[i] = true;
                X[i] = (RNG.nextFloat() * 2.0f - 1.0f) * radius;
                Y[i] = RNG.nextFloat() * 20.0f - 6.0f;
                Z[i] = (RNG.nextFloat() * 2.0f - 1.0f) * radius;
                SPEED[i] = 0.78f + RNG.nextFloat() * 0.48f;
                PHASE[i] = RNG.nextFloat() * 6.28f;
            }

            X[i] -= dx;
            Y[i] -= dy;
            Z[i] -= dz;
            if (!suspended) {
                float step = timeScale * SPEED[i];
                X[i] += windX * step;
                Y[i] += fall * step;
                Z[i] += windZ * step;
            }
            wrap(X, i, radius);
            wrap(Z, i, radius);
            while (Y[i] < -7.0f) Y[i] += 21.0f;
            while (Y[i] > 14.0f) Y[i] -= 21.0f;
        }
    }

    private static void wrap(float[] values, int i, float radius) {
        float span = radius * 2.0f;
        while (values[i] > radius) values[i] -= span;
        while (values[i] < -radius) values[i] += span;
    }

    private static void renderWindStreaks(
            VertexConsumer vc,
            Matrix4f matrix,
            Minecraft mc,
            Vec3 camera,
            CoreSample sample
    ) {
        int count = switch (ClientVisualConfig.QUALITY_PRESET.get()) {
            case POTATO -> 54;
            case BALANCED -> 96;
            case CINEMATIC -> 144;
            case CHAOS -> MAX_STREAKS;
        };
        if (sample.inEye()) count = Math.max(12, count / 5);
        float radius = ClientVisualConfig.QUALITY_PRESET.get() == ClientVisualConfig.QualityPreset.POTATO
                ? 12.0f : 18.0f;

        WeatherId weather = sample.dominantWeather();
        AtmospherePalette.Palette palette = AtmospherePalette.forWeather(weather);
        int r = Math.round(palette.streakR() * 255.0f);
        int g = Math.round(palette.streakG() * 255.0f);
        int b = Math.round(palette.streakB() * 255.0f);
        int baseAlpha = Math.round(palette.streakAlpha()
                * (float) Math.min(1.0, ClientWeatherState.smoothIntensity()) * 210.0f);

        float fall = switch (weather) {
            case HAILSTORM -> -1.45f;
            case HEAVY_DOWNPOUR, SUPERCELL_TEMPEST, ACID_SQUALL -> -1.1f;
            case WHITEOUT_BLIZZARD -> -0.26f;
            case ASHFALL_EMBER -> sample.anomalyFactor() >= 0.68 ? 0.34f : -0.14f;
            case SANDSTORM_HABOOB -> sample.anomalyFactor() >= 0.68 ? 0.22f : -0.05f;
            case ION_STORM -> 0.08f;
            default -> -0.6f;
        };
        float streakLength = switch (weather) {
            case HEAVY_DOWNPOUR, SUPERCELL_TEMPEST, ACID_SQUALL -> 1.45f;
            case HAILSTORM -> 0.55f;
            case WHITEOUT_BLIZZARD, SANDSTORM_HABOOB -> 0.85f;
            default -> 0.42f;
        };
        float halfWidth = weather == WeatherId.HAILSTORM ? 0.09f
                : ((weather == WeatherId.WHITEOUT_BLIZZARD || weather == WeatherId.SANDSTORM_HABOOB) ? 0.085f : 0.032f);
        float windX = (float) ClientWeatherState.smoothWindX();
        float windZ = (float) ClientWeatherState.smoothWindZ();
        float radiusSq = radius * radius;
        long ticks = mc.level.getGameTime();

        for (int i = 0; i < count; i++) {
            if (!SEEDED[i]) continue;
            int wx = (int) Math.floor(camera.x + X[i]);
            int wy = (int) Math.floor(camera.y + Y[i]);
            int wz = (int) Math.floor(camera.z + Z[i]);
            if (wy < RoofHeightCache.getSurfaceY(mc.level, wx, wz)) continue;

            float distSq = X[i] * X[i] + Z[i] * Z[i];
            if (distSq < 1.8f || distSq > radiusSq) continue;
            float edgeFade = Math.max(0.0f, 1.0f - (float) Math.sqrt(distSq) / radius);
            int alpha = Math.round(baseAlpha * (0.35f + 0.65f * edgeFade));
            if (alpha < 8) continue;

            float jitterY = MediumTimeController.isSuspended()
                    ? (float) Math.sin(ticks * 0.9f + PHASE[i]) * 0.025f : 0.0f;
            float x0 = X[i];
            float y0 = Y[i] + jitterY;
            float z0 = Z[i];
            float x1 = x0 - windX * streakLength * 0.55f;
            float y1 = y0 - fall * streakLength;
            float z1 = z0 - windZ * streakLength * 0.55f;
            float len = (float) Math.sqrt(distSq);
            float sx = (-Z[i] / len) * halfWidth;
            float sz = (X[i] / len) * halfWidth;

            vc.addVertex(matrix, x0 - sx, y0, z0 - sz).setColor(r, g, b, alpha);
            vc.addVertex(matrix, x0 + sx, y0, z0 + sz).setColor(r, g, b, alpha);
            vc.addVertex(matrix, x1 + sx, y1, z1 + sz).setColor(r, g, b, alpha);
            vc.addVertex(matrix, x1 - sx, y1, z1 - sz).setColor(r, g, b, alpha);
        }
    }

    private static void renderAurora(VertexConsumer vc, Matrix4f matrix, long tick, Vec3 camera, CoreSample sample) {
        int r = sample.dominantWeather() == WeatherId.ION_STORM ? 96 : 110;
        int g = sample.dominantWeather() == WeatherId.ION_STORM ? 210 : 240;
        int b = sample.dominantWeather() == WeatherId.ION_STORM ? 255 : 215;
        int peakAlpha = Math.round((float) (88.0 * ClientWeatherState.smoothIntensity()));
        float wave = tick * 0.015f;
        float radius = 150.0f;
        int segments = 16;

        for (int i = 0; i < segments; i++) {
            float t0 = (float) i / segments;
            float t1 = (float) (i + 1) / segments;
            float a0 = -1.2f + t0 * 2.4f;
            float a1 = -1.2f + t1 * 2.4f;
            float x0 = (float) Math.cos(a0) * radius;
            float z0 = (float) Math.sin(a0) * radius + (float) Math.sin(wave + t0 * 4.0f) * 14.0f;
            float x1 = (float) Math.cos(a1) * radius;
            float z1 = (float) Math.sin(a1) * radius + (float) Math.sin(wave + t1 * 4.0f) * 14.0f;
            float y0 = Math.max(18.0f, 100.0f - (float) camera.y)
                    + 36.0f + (float) Math.sin(wave * 1.4f + t0 * 6.0f) * 12.0f;
            float y1 = Math.max(18.0f, 100.0f - (float) camera.y)
                    + 36.0f + (float) Math.sin(wave * 1.4f + t1 * 6.0f) * 12.0f;
            int alpha0 = Math.round(peakAlpha * (float) Math.sin(t0 * Math.PI));
            int alpha1 = Math.round(peakAlpha * (float) Math.sin(t1 * Math.PI));

            vc.addVertex(matrix, x0, y0, z0).setColor(r, g, b, alpha0);
            vc.addVertex(matrix, x1, y1, z1).setColor(r, g, b, alpha1);
            vc.addVertex(matrix, x1, y1 + 34.0f, z1).setColor(168, 120, 255, 0);
            vc.addVertex(matrix, x0, y0 + 34.0f, z0).setColor(168, 120, 255, 0);
        }
    }

    private static void renderFreezeRing(VertexConsumer vc, Matrix4f matrix, Vec3 camera, float progress) {
        float radius = 18.0f + progress * 130.0f;
        float thickness = 1.5f * (1.0f - progress * 0.5f);
        int alpha = Math.round((1.0f - progress) * 140.0f);
        for (int i = 0; i < 24; i++) {
            double a0 = Math.PI * 2.0 * i / 24.0;
            double a1 = Math.PI * 2.0 * (i + 1) / 24.0;
            float c0 = (float) Math.cos(a0);
            float s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1);
            float s1 = (float) Math.sin(a1);
            float y = 24.0f - (float) camera.y;
            vc.addVertex(matrix, c0 * radius, y, s0 * radius).setColor(190, 240, 255, alpha);
            vc.addVertex(matrix, c0 * (radius + thickness), y, s0 * (radius + thickness)).setColor(190, 240, 255, alpha);
            vc.addVertex(matrix, c1 * (radius + thickness), y, s1 * (radius + thickness)).setColor(190, 240, 255, alpha);
            vc.addVertex(matrix, c1 * radius, y, s1 * radius).setColor(190, 240, 255, alpha);
        }
    }

    private static void renderMirage(VertexConsumer vc, Matrix4f matrix, Minecraft mc, Vec3 camera) {
        long dayTime = mc.level.getDayTime() % 24000L;
        if (dayTime < 3500L || dayTime > 8500L) return;
        BlockPos pos = BlockPos.containing(camera);
        var biome = mc.level.getBiome(pos);
        if (!biome.is(BiomeTags.IS_BADLANDS) && biome.value().getBaseTemperature() < 1.5f) return;

        int alpha = 32 + Math.round((float) (24.0 * (0.5 + 0.5 * Math.sin(mc.level.getGameTime() * 0.04))));
        for (int i = 0; i < 3; i++) {
            float angle = (float) (i * 0.55 - 0.55);
            float distance = 98.0f + i * 8.0f;
            float cx = (float) Math.cos(angle) * distance;
            float cz = (float) Math.sin(angle) * distance;
            float y = 2.0f;
            vc.addVertex(matrix, cx - 14.0f, y, cz).setColor(195, 228, 245, alpha);
            vc.addVertex(matrix, cx + 14.0f, y, cz).setColor(195, 228, 245, alpha);
            vc.addVertex(matrix, cx + 14.0f, y + 4.2f, cz).setColor(255, 232, 185, 0);
            vc.addVertex(matrix, cx - 14.0f, y + 4.2f, cz).setColor(255, 232, 185, 0);
        }
    }

    private static void spawnGhostCampfireWisps(Minecraft mc) {
        BlockPos center = mc.player.blockPosition();
        for (int i = 0; i < 5; i++) {
            int x = center.getX() + RNG.nextInt(17) - 8;
            int y = center.getY() + RNG.nextInt(7) - 3;
            int z = center.getZ() + RNG.nextInt(17) - 8;
            BlockPos pos = new BlockPos(x, y, z);
            BlockState state = mc.level.getBlockState(pos);
            if ((!state.is(Blocks.CAMPFIRE) && !state.is(Blocks.SOUL_CAMPFIRE))
                    || !state.hasProperty(CampfireBlock.LIT) || !state.getValue(CampfireBlock.LIT)) {
                continue;
            }
            mc.level.addParticle(
                    ParticleTypes.SOUL_FIRE_FLAME,
                    x + 0.3 + RNG.nextDouble() * 0.4,
                    y + 0.55,
                    z + 0.3 + RNG.nextDouble() * 0.4,
                    ClientWeatherState.smoothWindX() * 0.06,
                    0.05,
                    ClientWeatherState.smoothWindZ() * 0.06
            );
        }
    }
}
