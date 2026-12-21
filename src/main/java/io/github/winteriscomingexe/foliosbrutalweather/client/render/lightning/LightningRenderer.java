package io.github.winteriscomingexe.foliosbrutalweather.client.render.lightning;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.WeatherRenderRouter;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.atmosphere.StormVeilRenderer;
import io.github.winteriscomingexe.foliosbrutalweather.client.audio.StormAudioEngine;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.screen.FlashController;
import io.github.winteriscomingexe.foliosbrutalweather.client.state.ClientWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.core.lightning.BoltStyle;
import io.github.winteriscomingexe.foliosbrutalweather.core.lightning.LightningEnvelope;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.CoreSample;
import io.github.winteriscomingexe.foliosbrutalweather.platform.lightning.StrikePayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Pooled lightning renderer using double-precision world anchors and flat primitive segment slabs.
 */
public final class LightningRenderer {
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
        int core = payload.rodRedirected() ? 0xB8F4FF : 0xF4F7FF;
        int halo = payload.ghostFreeze() ? 0x756BFF : 0x75CFFF;
        BoltPool.spawnBolt(
                payload.style(), payload.x(), payload.y(), payload.z(), payload.topOffsetY(),
                0.0f, payload.lifeTicks(), payload.ghostFreeze(), core, halo,
                payload.rodRedirected() ? 0.82f : 1.0f, payload.seed(), true
        );
        BoltPool.spawnGroundGlow(payload.x(), payload.y(), payload.z(), 8, halo);
        if (mc.level != null && mc.player != null) {
            double distance = mc.player.distanceToSqr(payload.x(), payload.y(), payload.z());
            double blocks = Math.sqrt(distance);
            FlashController.trigger((float) Math.max(0.10, 1.0 - blocks / 180.0), core, mc.level.getGameTime());
            StormAudioEngine.queueThunder(payload.x(), payload.y(), payload.z(), blocks,
                    mc.level.getGameTime(), false);
        }
    }

    public static void handleImpact(StrikePayloads.StrikeImpactPayload payload) {
        onImpact(payload);
    }

    public static void reset() {
        BoltPool.reset();
        FlashController.reset();
    }

    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        Vec3 camera = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        WeatherRenderRouter.PipelineMode pipeline = WeatherRenderRouter.resolve(mc);
        boolean safe = pipeline == WeatherRenderRouter.PipelineMode.SAFE_OVERRIDE;
        renderBolts(buffers, poseStack.last(), camera, safe);
        renderTelegraphs(buffers, poseStack.last(), camera);
        renderGlowDiscs(buffers, poseStack.last(), camera);

        CoreSample sample = ClientWeatherState.currentTarget();
        if (sample.hasActiveStorm() && !sample.inEye()
                && mc.player != null && mc.player.getY() >= mc.level.getSeaLevel() - 24.0) {
            StormVeilRenderer.render(poseStack, buffers, sample.dominantWeather(),
                    (float) ClientWeatherState.smoothIntensity(), mc.level.getGameTime());
        }
        buffers.endBatch();
        poseStack.popPose();
    }

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        render(event);
    }

    private static void renderBolts(MultiBufferSource buffers, PoseStack.Pose pose, Vec3 camera, boolean safe) {
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        VertexConsumer halo = safe ? null : buffers.getBuffer(RenderType.lines());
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
                    line(halo, pose, x1, y1, z1, x2, y2, z2, hr, hg, hb, 0.32f * brightness);
                }
                float depthScale = BoltPool.SEG_DEPTH[idx] == 0 ? 1.0f : 0.68f;
                line(lines, pose, x1, y1, z1, x2, y2, z2,
                        cr, cg, cb, Math.min(1.0f, brightness), width * depthScale);
            }
        }
    }

    private static void renderTelegraphs(MultiBufferSource buffers, PoseStack.Pose pose, Vec3 camera) {
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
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
                        r, g, b, 0.85f * (1.0f - phase));
            }
        }
    }

    private static void renderGlowDiscs(MultiBufferSource buffers, PoseStack.Pose pose, Vec3 camera) {
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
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
                        r, g, b, 0.22f * (1.0f - t));
            }
        }
    }

    private static void line(
            VertexConsumer consumer, PoseStack.Pose pose,
            float x1, float y1, float z1, float x2, float y2, float z2,
            float r, float g, float b, float a
    ) {
        line(consumer, pose, x1, y1, z1, x2, y2, z2, r, g, b, a, 1.0f);
    }

    private static void line(
            VertexConsumer consumer, PoseStack.Pose pose,
            float x1, float y1, float z1, float x2, float y2, float z2,
            float r, float g, float b, float a, float width
    ) {
        consumer.vertex(pose, x1, y1, z1).color(r, g, b, a).normal(pose, 0.0f, 1.0f, 0.0f).endVertex();
        consumer.vertex(pose, x2, y2, z2).color(r, g, b, a).normal(pose, 0.0f, 1.0f, 0.0f).endVertex();
    }
}
