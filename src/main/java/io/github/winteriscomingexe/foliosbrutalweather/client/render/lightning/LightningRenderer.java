package io.github.winteriscomingexe.foliosbrutalweather.client.render.lightning;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.WeatherRenderRouter;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.atmosphere.StormVeilRenderer;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.StormRenderTypes;
import io.github.winteriscomingexe.foliosbrutalweather.client.audio.StormAudioEngine;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.screen.FlashController;
import io.github.winteriscomingexe.foliosbrutalweather.client.state.ClientWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.core.lightning.BoltStyle;
import io.github.winteriscomingexe.foliosbrutalweather.core.lightning.LightningEnvelope;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.CoreSample;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;
import io.github.winteriscomingexe.foliosbrutalweather.platform.lightning.StrikePayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.Random;

/**
 * Pooled lightning renderer using double-precision world anchors and flat primitive segment slabs.
 */
public final class LightningRenderer {
    private static final Random AMBIENT_RNG = new Random(0xB017L);
    private static long lastAmbientTick = Long.MIN_VALUE;

    private LightningRenderer() {
    }

    public static void onTelegraph(StrikePayloads.StrikeTelegraphPayload payload) {
        int rgb = payload.invertedPreEcho() ? 0x7CEBFF : 0xF5F5E8;
        BoltPool.spawnTelegraph(payload.x(), payload.y(), payload.z(), payload.leadTicks(), rgb);
    }

    public static void handleTelegraph(StrikePayloads.StrikeTelegraphPayload payload) {
        onTelegraph(payload);
    }

    public static void onImpact(StrikePayloads.StrikeImpactPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        double distance = camera.distanceTo(new Vec3(payload.x(), payload.y(), payload.z()));
        int core = payload.rodRedirected() ? 0xB8F4FF : 0xF4F7FF;
        int halo = payload.ghostFreeze() ? 0x756BFF : 0x75CFFF;
        BoltPool.spawnBolt(
                payload.style(), payload.x(), payload.y(), payload.z(), payload.topOffsetY(),
                (float) distance, payload.lifeTicks(), payload.ghostFreeze(), core, halo,
                payload.rodRedirected() ? 0.82f : 1.0f, payload.seed(), true
        );
        BoltPool.spawnGroundGlow(payload.x(), payload.y(), payload.z(), 8, halo);
        if (mc.player != null) {
            FlashController.trigger((float) Math.max(0.10, 1.0 - distance / 180.0), core, mc.level.getGameTime());
            StormAudioEngine.queueThunder(payload.x(), payload.y(), payload.z(), distance,
                    mc.level.getGameTime(), false);
        }
    }

    public static void handleImpact(StrikePayloads.StrikeImpactPayload payload) {
        onImpact(payload);
    }

    public static void reset() {
        BoltPool.reset();
        FlashController.reset();
        StormVeilRenderer.reset();
        lastAmbientTick = Long.MIN_VALUE;
    }

    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        Vec3 camera = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        try {
            WeatherRenderRouter.PipelineMode pipeline = WeatherRenderRouter.resolve(mc);
            boolean safe = pipeline == WeatherRenderRouter.PipelineMode.SAFE_OVERRIDE;
            CoreSample sample = ClientWeatherState.currentTarget();
            if (!safe && sample.hasActiveStorm() && !sample.inEye()
                    && sample.dominantWeather() == WeatherId.SUPERCELL_TEMPEST) {
                renderStormWall(buffers, poseStack.last().pose(), sample);
            }
            StormVeilRenderer.render(
                    buffers, poseStack.last().pose(), camera, sample, safe
            );
            buffers.endBatch(StormRenderTypes.STORM_TRANSLUCENT);

            spawnAmbientBolt(mc, sample);
            renderBolts(buffers, poseStack.last(), camera, safe);
            renderTelegraphs(buffers, poseStack.last(), camera);
            renderGlowDiscs(buffers, poseStack.last(), camera);
            buffers.endBatch(RenderType.lightning());
        } finally {
            buffers.endBatch(StormRenderTypes.STORM_TRANSLUCENT);
            buffers.endBatch(RenderType.lightning());
            poseStack.popPose();
        }
    }

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        render(event);
    }

    private static void renderBolts(MultiBufferSource buffers, PoseStack.Pose pose, Vec3 camera, boolean safe) {
        VertexConsumer lines = buffers.getBuffer(RenderType.lightning());
        VertexConsumer halo = safe ? null : lines;
        for (int bolt = 0; bolt < BoltPool.MAX_BOLTS; bolt++) {
            if (!BoltPool.ACTIVE[bolt]) continue;
            float life = Math.max(1.0f, BoltPool.LIFE_TICKS[bolt]);
            float age01 = BoltPool.AGE_TICKS[bolt] / life;
            float brightness = LightningEnvelope.brightness(age01, BoltPool.GHOST_FREEZE[bolt]);
            float reveal = LightningEnvelope.revealFraction(age01);
            int visible = Math.max(1, (int) (BoltPool.SEG_COUNT[bolt] * reveal));
            int base = bolt * BoltPool.MAX_SEGMENTS_PER_BOLT;
            float cr = ((BoltPool.CORE_RGB[bolt] >> 16) & 255) / 255.0f;
            float cg = ((BoltPool.CORE_RGB[bolt] >> 8) & 255) / 255.0f;
            float cb = (BoltPool.CORE_RGB[bolt] & 255) / 255.0f;
            float hr = ((BoltPool.HALO_RGB[bolt] >> 16) & 255) / 255.0f;
            float hg = ((BoltPool.HALO_RGB[bolt] >> 8) & 255) / 255.0f;
            float hb = (BoltPool.HALO_RGB[bolt] & 255) / 255.0f;
            float width = BoltPool.WIDTH_SCALE[bolt];
            // Subtract camera in double precision before converting to float.
            for (int s = 0; s < visible; s++) {
                int idx = base + s;
                float x1 = (float) (BoltPool.ANCHOR_X[bolt] - camera.x + BoltPool.SEG_SX[idx]);
                float y1 = (float) (BoltPool.ANCHOR_Y[bolt] - camera.y + BoltPool.SEG_SY[idx]);
                float z1 = (float) (BoltPool.ANCHOR_Z[bolt] - camera.z + BoltPool.SEG_SZ[idx]);
                float x2 = (float) (BoltPool.ANCHOR_X[bolt] - camera.x + BoltPool.SEG_EX[idx]);
                float y2 = (float) (BoltPool.ANCHOR_Y[bolt] - camera.y + BoltPool.SEG_EY[idx]);
                float z2 = (float) (BoltPool.ANCHOR_Z[bolt] - camera.z + BoltPool.SEG_EZ[idx]);
                if (halo != null) {
                    line(halo, pose, x1, y1, z1, x2, y2, z2, hr, hg, hb,
                            0.32f * brightness, BoltPool.haloWidthMultiplier() * width);
                }
                float depthScale = BoltPool.SEG_DEPTH[idx] == 0 ? 1.0f : 0.68f;
                line(lines, pose, x1, y1, z1, x2, y2, z2,
                        cr, cg, cb, Math.min(1.0f, brightness), width * depthScale);
            }
        }
    }

    private static void renderTelegraphs(MultiBufferSource buffers, PoseStack.Pose pose, Vec3 camera) {
        VertexConsumer lines = buffers.getBuffer(RenderType.lightning());
        for (int i = 0; i < BoltPool.MAX_TELEGRAPHS; i++) {
            if (!BoltPool.TEL_ACTIVE[i]) continue;
            float phase = BoltPool.TEL_AGE[i] / Math.max(1.0f, BoltPool.TEL_LIFE[i]);
            float radius = 1.8f + phase * 4.0f;
            float r = ((BoltPool.TEL_RGB[i] >> 16) & 255) / 255.0f;
            float g = ((BoltPool.TEL_RGB[i] >> 8) & 255) / 255.0f;
            float b = (BoltPool.TEL_RGB[i] & 255) / 255.0f;
            for (int n = 0; n < 16; n++) {
                double a0 = Math.PI * 2.0 * n / 16.0;
                double a1 = Math.PI * 2.0 * (n + 1) / 16.0;
                line(lines, pose,
                        (float) (BoltPool.TEL_X[i] - camera.x + Math.cos(a0) * radius),
                        (float) (BoltPool.TEL_Y[i] - camera.y + 0.12),
                        (float) (BoltPool.TEL_Z[i] - camera.z + Math.sin(a0) * radius),
                        (float) (BoltPool.TEL_X[i] - camera.x + Math.cos(a1) * radius),
                        (float) (BoltPool.TEL_Y[i] - camera.y + 0.12),
                        (float) (BoltPool.TEL_Z[i] - camera.z + Math.sin(a1) * radius),
                        r, g, b, 0.85f * (1.0f - phase), 1.35f);
            }
        }
    }

    private static void renderGlowDiscs(MultiBufferSource buffers, PoseStack.Pose pose, Vec3 camera) {
        VertexConsumer lines = buffers.getBuffer(RenderType.lightning());
        for (int i = 0; i < BoltPool.MAX_GLOW_DISCS; i++) {
            if (!BoltPool.DISC_ACTIVE[i]) continue;
            float t = BoltPool.DISC_AGE[i] / Math.max(1.0f, BoltPool.DISC_LIFE[i]);
            float radius = 1.5f + t * 5.0f;
            int rgb = BoltPool.DISC_RGB[i];
            float r = ((rgb >> 16) & 255) / 255.0f;
            float g = ((rgb >> 8) & 255) / 255.0f;
            float b = (rgb & 255) / 255.0f;
            for (int n = 0; n < 20; n++) {
                double a0 = Math.PI * 2.0 * n / 20.0;
                double a1 = Math.PI * 2.0 * (n + 1) / 20.0;
                line(lines, pose,
                        (float) (BoltPool.DISC_X[i] - camera.x + Math.cos(a0) * radius),
                        (float) (BoltPool.DISC_Y[i] - camera.y + 0.04),
                        (float) (BoltPool.DISC_Z[i] - camera.z + Math.sin(a0) * radius),
                        (float) (BoltPool.DISC_X[i] - camera.x + Math.cos(a1) * radius),
                        (float) (BoltPool.DISC_Y[i] - camera.y + 0.04),
                        (float) (BoltPool.DISC_Z[i] - camera.z + Math.sin(a1) * radius),
                        r, g, b, 0.22f * (1.0f - t), 0.75f);
            }
        }
    }

    private static void line(
            VertexConsumer consumer, PoseStack.Pose pose,
            float x1, float y1, float z1, float x2, float y2, float z2,
            float r, float g, float b, float a, float width
    ) {
            float dx = x2 - x1;
            float dy = y2 - y1;
            float dz = z2 - z1;
            float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (length < 1.0e-5f) return;
            dx /= length;
            dy /= length;
            dz /= length;
            float mx = (x1 + x2) * 0.5f;
            float my = (y1 + y2) * 0.5f;
            float mz = (z1 + z2) * 0.5f;
            float sx = dy * -mz - dz * -my;
            float sy = dz * -mx - dx * -mz;
            float sz = dx * -my - dy * -mx;
            float sideLength = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
            if (sideLength < 1.0e-5f) {
                sx = -dz;
                sy = 0.0f;
                sz = dx;
                sideLength = (float) Math.sqrt(sx * sx + sz * sz);
            }
            if (sideLength < 1.0e-5f) {
                sx = 1.0f;
                sy = 0.0f;
                sz = 0.0f;
                sideLength = 1.0f;
            }
            float halfWidth = Math.max(0.025f, 0.055f * width);
            sx = sx / sideLength * halfWidth;
            sy = sy / sideLength * halfWidth;
            sz = sz / sideLength * halfWidth;

            consumer.addVertex(pose, x1 - sx, y1 - sy, z1 - sz).setColor(r, g, b, a);
            consumer.addVertex(pose, x1 + sx, y1 + sy, z1 + sz).setColor(r, g, b, a);
            consumer.addVertex(pose, x2 + sx, y2 + sy, z2 + sz).setColor(r, g, b, a);
            consumer.addVertex(pose, x2 - sx, y2 - sy, z2 - sz).setColor(r, g, b, a);
        }

        private static void renderStormWall(MultiBufferSource buffers, Matrix4f matrix, CoreSample sample) {
            VertexConsumer vc = buffers.getBuffer(StormRenderTypes.STORM_TRANSLUCENT);
            float dirX = (float) sample.dirToCoreX();
            float dirZ = (float) sample.dirToCoreZ();
            float dirLength = (float) Math.sqrt(dirX * dirX + dirZ * dirZ);
            if (dirLength < 1.0e-4f) return;
            dirX /= dirLength;
            dirZ /= dirLength;
            float centerX = dirX * 205.0f;
            float centerZ = dirZ * 205.0f;
            float halfWidth = 112.0f;
            int segments = 28;
            float intensity = (float) ClientWeatherState.smoothIntensity();

            for (int i = 0; i < segments; i++) {
                float t0 = (float) i / segments;
                float t1 = (float) (i + 1) / segments;
                float side0 = (t0 * 2.0f - 1.0f) * halfWidth;
                float side1 = (t1 * 2.0f - 1.0f) * halfWidth;
                float curve0 = (1.0f - side0 * side0 / (halfWidth * halfWidth)) * 30.0f;
                float curve1 = (1.0f - side1 * side1 / (halfWidth * halfWidth)) * 30.0f;
                float x0 = centerX - dirZ * side0;
                float z0 = centerZ + dirX * side0;
                float x1 = centerX - dirZ * side1;
                float z1 = centerZ + dirX * side1;
                int alpha = Math.round((72.0f + 36.0f * (1.0f - Math.abs(t0 * 2.0f - 1.0f))) * intensity);
                vc.addVertex(matrix, x0, -18.0f, z0).setColor(24, 31, 43, alpha);
                vc.addVertex(matrix, x1, -18.0f, z1).setColor(24, 31, 43, alpha);
                vc.addVertex(matrix, x1, 50.0f + curve1, z1).setColor(20, 27, 38, 0);
                vc.addVertex(matrix, x0, 50.0f + curve0, z0).setColor(20, 27, 38, 0);
            }
        }

        private static void spawnAmbientBolt(Minecraft mc, CoreSample sample) {
            if (mc.player == null || !sample.hasActiveStorm()
                    || (sample.dominantWeather() != WeatherId.HEAVY_DOWNPOUR
                    && sample.dominantWeather() != WeatherId.SUPERCELL_TEMPEST
                    && sample.dominantWeather() != WeatherId.ION_STORM)) {
                return;
            }
            long tick = mc.level.getGameTime();
            if (tick == lastAmbientTick) return;
            lastAmbientTick = tick;
            float intensity = (float) ClientWeatherState.smoothIntensity();
            if (intensity < 0.28f) return;
            float chance = sample.dominantWeather() == WeatherId.HEAVY_DOWNPOUR ? 0.002f
                    : (sample.dominantWeather() == WeatherId.ION_STORM ? 0.012f : 0.006f);
            if (AMBIENT_RNG.nextFloat() > intensity * chance) return;

            double direction = AMBIENT_RNG.nextDouble() * Math.PI * 2.0;
            double distance = 42.0 + AMBIENT_RNG.nextDouble() * 110.0;
            double x = mc.player.getX() + Math.cos(direction) * distance;
            double z = mc.player.getZ() + Math.sin(direction) * distance;
            double y = Math.max(mc.level.getSeaLevel() + 24.0,
                    mc.player.getY() + 28.0 + AMBIENT_RNG.nextDouble() * 46.0);
            boolean ion = sample.dominantWeather() == WeatherId.ION_STORM;
            int core = ion ? 0xD5F9FF : 0xF5F7FF;
            int halo = ion ? 0x54CFFF : 0x879EFF;
            BoltPool.spawnBolt(
                    ion ? BoltStyle.ION_WEB
                            : (sample.dominantWeather() == WeatherId.HEAVY_DOWNPOUR
                            ? BoltStyle.GROUND_STRIKE : BoltStyle.CLOUD_SHEET),
                    x, y, z, 22.0f, (float) distance, 14, false, core, halo,
                    0.8f * intensity, AMBIENT_RNG.nextLong(), false
            );
        }
    }
}
