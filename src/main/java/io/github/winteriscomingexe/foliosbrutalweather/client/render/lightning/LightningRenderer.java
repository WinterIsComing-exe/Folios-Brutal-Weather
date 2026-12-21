package io.github.winteriscomingexe.foliosbrutalweather.client.render.lightning;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.winteriscomingexe.foliosbrutalweather.client.audio.StormAudioEngine;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.StormRenderTypes;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.WeatherRenderRouter;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.atmosphere.StormVeilRenderer;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.screen.FlashController;
import io.github.winteriscomingexe.foliosbrutalweather.client.state.ClientWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.client.state.MediumTimeController;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;
import io.github.winteriscomingexe.foliosbrutalweather.core.lightning.BoltStyle;
import io.github.winteriscomingexe.foliosbrutalweather.core.lightning.LightningEnvelope;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.CoreSample;
import io.github.winteriscomingexe.foliosbrutalweather.platform.config.ClientVisualConfig;
import io.github.winteriscomingexe.foliosbrutalweather.platform.lightning.StrikePayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.Random;

/**
 * Dual-batch weather renderer:
 * 1) StormRenderTypes.STORM_TRANSLUCENT (true alpha blend) -> Dark anvil skirt & wind-angled streaks
 * 2) RenderType.lightning() (additive glow) -> Bolts, halos, Ion webs, auroras, rings & mirages
 */
public final class LightningRenderer {
    private static final int SEG_RING = 24;
    private static float ambientSpawnAccum = 0.0f;
    private static long lastFrameNanos = 0L;
    private static float cameraShakeAmount = 0.0f;
    private static final Random AMBIENT_RNG = new Random();

    private LightningRenderer() {
    }

    public static void reset() {
        ambientSpawnAccum = 0.0f;
        lastFrameNanos = 0L;
        cameraShakeAmount = 0.0f;
        BoltPool.reset();
        StormVeilRenderer.reset();
    }

    public static void handleTelegraph(StrikePayloads.StrikeTelegraphPayload p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        int color = p.invertedPreEcho() ? 0x9AE6FF : 0xFFE5A3;
        BoltPool.spawnTelegraph(p.x(), p.y() + 0.08, p.z(), p.leadTicks(), color);
        if (p.invertedPreEcho()) {
            double dist = mc.gameRenderer.getMainCamera().getPosition().distanceTo(new Vec3(p.x(), p.y(), p.z()));
            StormAudioEngine.queueThunder(p.x(), p.y(), p.z(), dist, mc.level.getGameTime(), true);
        }
    }

    public static void handleImpact(StrikePayloads.StrikeImpactPayload p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        double dist = cam.distanceTo(new Vec3(p.x(), p.y(), p.z()));

        CoreSample sample = ClientWeatherState.currentTarget();
        boolean isAcidSynergy = "corrosive_tempest".equals(sample.synergyId());
        boolean isIon = sample.dominantWeather() == WeatherId.ION_STORM || "aurora_fracture".equals(sample.synergyId());

        int coreRgb = isIon ? 0xF0FDFF : (isAcidSynergy ? 0xECFFD6 : 0xFFFFFF);
        int haloRgb = isIon ? 0x38BDF8 : (isAcidSynergy ? 0x84CC16 : 0xA5C8FF);

        BoltPool.spawnBolt(
                p.style(), p.x(), p.y(), p.z(), p.topOffsetY(),
                (float) dist, p.lifeTicks(), p.ghostFreeze(),
                coreRgb, haloRgb, p.rodRedirected() ? 1.25f : 1.0f, p.seed(), true
        );
        BoltPool.spawnGroundGlow(p.x(), p.y() + 0.06, p.z(), 6, haloRgb);

        float flashStrength = (float) Math.max(0.0, 1.0 - dist / 260.0);
        FlashController.trigger(flashStrength, haloRgb, mc.level.getGameTime());

        if (dist < 140.0) {
            float shakeScale = ClientVisualConfig.CAMERA_SHAKE_SCALE.get().floatValue();
            cameraShakeAmount = Math.max(cameraShakeAmount, (float) (1.0 - dist / 140.0) * 0.45f * shakeScale);
        }

        StormAudioEngine.queueThunder(p.x(), p.y(), p.z(), dist, mc.level.getGameTime(), false);
    }

    public static void stressSpawn(int count, String styleFilter) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        BoltStyle[] styles = BoltStyle.values();

        int clamped = Math.max(1, Math.min(BoltPool.MAX_BOLTS, count));
        for (int i = 0; i < clamped; i++) {
            BoltStyle chosen = switch (styleFilter.toLowerCase()) {
                case "ground" -> BoltStyle.GROUND_STRIKE;
                case "upward" -> BoltStyle.UPWARD_PILLAR;
                case "sheet" -> BoltStyle.CLOUD_SHEET;
                case "ionweb" -> BoltStyle.ION_WEB;
                default -> styles[AMBIENT_RNG.nextInt(styles.length)];
            };
            double angle = (Math.PI * 2.0) * (i / (double) clamped) + AMBIENT_RNG.nextDouble() * 0.25;
            double dist = 45.0 + AMBIENT_RNG.nextDouble() * 190.0;
            double ax = cam.x + Math.cos(angle) * dist;
            double az = cam.z + Math.sin(angle) * dist;
            double ay = (chosen == BoltStyle.CLOUD_SHEET || chosen == BoltStyle.ION_WEB)
                    ? Math.max(185.0, cam.y + 85.0)
                    : cam.y - 4.0;
            int core = chosen == BoltStyle.ION_WEB ? 0xECFEFF : 0xFFFFFF;
            int halo = chosen == BoltStyle.ION_WEB ? 0x22D3EE : (chosen == BoltStyle.UPWARD_PILLAR ? 0xC4B5FD : 0x93C5FD);
            BoltPool.spawnBolt(chosen, ax, ay, az, 120.0f, (float) dist,
                    22 + AMBIENT_RNG.nextInt(14), chosen == BoltStyle.ION_WEB || AMBIENT_RNG.nextBoolean(),
                    core, halo, 1.0f, AMBIENT_RNG.nextLong(), true);
        }
        FlashController.trigger(0.75f, 0xBAE6FD, mc.level.getGameTime());
    }

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        WeatherRenderRouter.PipelineMode mode = WeatherRenderRouter.resolve(mc);
        RenderLevelStageEvent.Stage desired = (mode == WeatherRenderRouter.PipelineMode.STANDARD)
                ? RenderLevelStageEvent.Stage.AFTER_TRIPWIRE_BLOCKS
                : RenderLevelStageEvent.Stage.AFTER_PARTICLES;
        if (event.getStage() != desired) return;

        long nowNanos = System.nanoTime();
        float frameMs = lastFrameNanos == 0L ? 16.6f : Math.min(80.0f, (nowNanos - lastFrameNanos) / 1_000_000.0f);
        lastFrameNanos = nowNanos;
        BoltPool.updateAutoThrottle(frameMs);

        boolean deepUnderground = ClientWeatherState.localShelter().isDeepIndoor();
        float dtTicks = 0.0f;
        if (!mc.isPaused()) {
            dtTicks = Math.min(2.0f, frameMs / 50.0f);
            float timeScale = (float) MediumTimeController.currentScale();
            BoltPool.advance(dtTicks * (timeScale < 0.25f ? 0.15f : 1.0f));
            FlashController.tickDecay(dtTicks);
            cameraShakeAmount = Math.max(0.0f, cameraShakeAmount - dtTicks * 0.08f);
            if (!deepUnderground) {
                spawnAmbientStormBolts(mc, dtTicks);
            }
        }

        if (deepUnderground) {
            return;
        }

        CoreSample sample = ClientWeatherState.currentTarget();
        boolean drawSkirt = sample.hasActiveStorm() && ClientWeatherState.smoothIntensity() > 0.06;

        PoseStack poseStack = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();

        poseStack.pushPose();
        try {
            if (cameraShakeAmount > 0.005f) {
                float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
                double smoothT = mc.level.getGameTime() + partial;
                float sx = (float) Math.sin(smoothT * 2.7) * cameraShakeAmount * 0.12f;
                float sy = (float) Math.cos(smoothT * 3.3) * cameraShakeAmount * 0.09f;
                poseStack.translate(sx, sy, 0.0f);
            }

            Matrix4f mat = poseStack.last().pose();

            VertexConsumer transVc = bufferSource.getBuffer(StormRenderTypes.STORM_TRANSLUCENT);
            if (drawSkirt) {
                renderPolarStormSkirt(transVc, mat, cam, sample, mode);
            }
            StormVeilRenderer.renderTranslucentInBatch(transVc, mat, cam, sample, dtTicks);
            bufferSource.endBatch(StormRenderTypes.STORM_TRANSLUCENT);

            VertexConsumer lightVc = bufferSource.getBuffer(RenderType.lightning());
            StormVeilRenderer.renderAdditiveInBatch(lightVc, mat, cam, sample, dtTicks);
            renderAllBolts(lightVc, mat, cam);
            renderTelegraphRings(lightVc, mat, cam);
            renderGroundGlowDiscs(lightVc, mat, cam);
            bufferSource.endBatch(RenderType.lightning());
        } finally {
            bufferSource.endBatch(StormRenderTypes.STORM_TRANSLUCENT);
            bufferSource.endBatch(RenderType.lightning());
            poseStack.popPose();
        }
    }

    private static void spawnAmbientStormBolts(Minecraft mc, float dtTicks) {
        CoreSample sample = ClientWeatherState.currentTarget();
        if (!sample.hasActiveStorm() || sample.inEye()) return;
        double intensity = ClientWeatherState.smoothIntensity();
        if (intensity < 0.25) return;

        WeatherId w = sample.dominantWeather();
        boolean isSupercell = w == WeatherId.SUPERCELL_TEMPEST
                || "corrosive_tempest".equals(sample.synergyId())
                || "dry_lightning_haboob".equals(sample.synergyId());
        boolean isIon = w == WeatherId.ION_STORM || "aurora_fracture".equals(sample.synergyId());
        if (!isSupercell && !isIon) return;

        float ratePerSec = switch (ClientVisualConfig.QUALITY_PRESET.get()) {
            case POTATO -> 1.8f;
            case BALANCED -> 4.2f;
            case CINEMATIC -> 7.5f;
            case CHAOS -> 13.0f;
        };
        ratePerSec *= (float) (intensity * (isIon ? 1.35 : 0.95) * BoltPool.throttleFactor());
        ambientSpawnAccum = Math.min(2.0f, ambientSpawnAccum + (dtTicks / 20.0f) * ratePerSec);

        while (ambientSpawnAccum >= 1.0f) {
            ambientSpawnAccum -= 1.0f;
            Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();

            double baseAngle = (sample.dirToCoreX() != 0.0 || sample.dirToCoreZ() != 0.0)
                    ? Math.atan2(sample.dirToCoreZ(), sample.dirToCoreX())
                    : AMBIENT_RNG.nextDouble() * Math.PI * 2.0;
            double spread = sample.distToCoreCenter() < 120.0 ? Math.PI * 2.0 : 1.5;
            double angle = baseAngle + (AMBIENT_RNG.nextDouble() * 2.0 - 1.0) * spread;
            double dist = 110.0 + AMBIENT_RNG.nextDouble() * 260.0;

            boolean rupture = sample.anomalyFactor() >= 0.55;
            BoltStyle style;
            if (isIon && rupture && AMBIENT_RNG.nextDouble() < 0.42) {
                style = BoltStyle.ION_WEB;
            } else if (AMBIENT_RNG.nextDouble() < 0.58) {
                style = BoltStyle.CLOUD_SHEET;
            } else if (rupture && AMBIENT_RNG.nextDouble() < 0.35) {
                style = BoltStyle.UPWARD_PILLAR;
            } else {
                style = BoltStyle.GROUND_STRIKE;
            }

            double ax = cam.x + Math.cos(angle) * dist;
            double az = cam.z + Math.sin(angle) * dist;
            double ay = (style == BoltStyle.CLOUD_SHEET || style == BoltStyle.ION_WEB)
                    ? Math.max(192.0, cam.y + 82.0 + AMBIENT_RNG.nextDouble() * 28.0)
                    : cam.y - 10.0;

            int halo = isIon ? 0x22D3EE : ("corrosive_tempest".equals(sample.synergyId()) ? 0x84CC16 : 0x93C5FD);
            int core = isIon ? 0xECFEFF : 0xFFFFFF;
            BoltPool.spawnBolt(style, ax, ay, az, 125.0f, (float) dist,
                    rupture ? 24 : 13, rupture && AMBIENT_RNG.nextDouble() < 0.45,
                    core, halo, style == BoltStyle.ION_WEB ? 1.1f : 0.9f,
                    AMBIENT_RNG.nextLong(), false);

            if (AMBIENT_RNG.nextDouble() < 0.25) {
                FlashController.trigger((float) (0.28 * intensity), halo, mc.level.getGameTime());
            }
        }
    }

    private static void renderAllBolts(VertexConsumer vc, Matrix4f mat, Vec3 cam) {
        float haloMul = BoltPool.haloWidthMultiplier();
        for (int b = 0; b < BoltPool.MAX_BOLTS; b++) {
            if (!BoltPool.ACTIVE[b]) continue;
            float age01 = BoltPool.AGE_TICKS[b] / BoltPool.LIFE_TICKS[b];
            float bright = LightningEnvelope.brightness(age01, BoltPool.GHOST_FREEZE[b]);
            if (bright <= 0.02f) continue;

            float relAX = (float) (BoltPool.ANCHOR_X[b] - cam.x);
            float relAY = (float) (BoltPool.ANCHOR_Y[b] - cam.y);
            float relAZ = (float) (BoltPool.ANCHOR_Z[b] - cam.z);

            int base = b * BoltPool.MAX_SEGMENTS_PER_BOLT;
            int segCount = BoltPool.SEG_COUNT[b];
            int visibleLimit = Math.max(1, (int) Math.ceil(segCount * LightningEnvelope.revealFraction(age01)));

            int coreR = (BoltPool.CORE_RGB[b] >> 16) & 255;
            int coreG = (BoltPool.CORE_RGB[b] >> 8) & 255;
            int coreB = BoltPool.CORE_RGB[b] & 255;
            int haloR = (BoltPool.HALO_RGB[b] >> 16) & 255;
            int haloG = (BoltPool.HALO_RGB[b] >> 8) & 255;
            int haloB = BoltPool.HALO_RGB[b] & 255;

            int coreAlpha = Math.min(255, Math.round(235 * Math.min(1.0f, bright)));
            int haloAlpha = Math.min(255, Math.round(92 * Math.min(1.0f, bright)));
            float widthScale = BoltPool.WIDTH_SCALE[b];

            for (int s = 0; s < visibleLimit; s++) {
                int idx = base + s;
                float x0 = relAX + BoltPool.SEG_SX[idx];
                float y0 = relAY + BoltPool.SEG_SY[idx];
                float z0 = relAZ + BoltPool.SEG_SZ[idx];
                float x1 = relAX + BoltPool.SEG_EX[idx];
                float y1 = relAY + BoltPool.SEG_EY[idx];
                float z1 = relAZ + BoltPool.SEG_EZ[idx];

                float dx = x1 - x0;
                float dy = y1 - y0;
                float dz = z1 - z0;
                float mx = (x0 + x1) * 0.5f;
                float my = (y0 + y1) * 0.5f;
                float mz = (z0 + z1) * 0.5f;

                float rx = dy * mz - dz * my;
                float ry = dz * mx - dx * mz;
                float rz = dx * my - dy * mx;
                float rLen = (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
                if (rLen < 1e-4f) continue;
                rx /= rLen;
                ry /= rLen;
                rz /= rLen;

                float midDist = (float) Math.sqrt(mx * mx + my * my + mz * mz);
                float subPixelFloor = midDist * 0.0022f;
                float maxCloseCap = Math.max(0.28f, midDist * 0.025f);
                int depth = BoltPool.SEG_DEPTH[idx];
                float baseW = (depth == 0 ? 0.44f : (depth == 1 ? 0.24f : 0.14f)) * widthScale;
                float coreW = Math.max(subPixelFloor, Math.min(maxCloseCap, baseW));
                float haloW = coreW * haloMul;

                emitQuad(vc, mat, x0, y0, z0, x1, y1, z1, rx * haloW, ry * haloW, rz * haloW,
                        haloR, haloG, haloB, haloAlpha);
                emitQuad(vc, mat, x0, y0, z0, x1, y1, z1, rx * coreW, ry * coreW, rz * coreW,
                        coreR, coreG, coreB, coreAlpha);
            }
        }
    }

    private static void renderPolarStormSkirt(
            VertexConsumer vc,
            Matrix4f mat,
            Vec3 cam,
            CoreSample sample,
            WeatherRenderRouter.PipelineMode mode
    ) {
        if (sample.dominantWeather() == WeatherId.CLEAR) return;
        double dirLen = Math.hypot(sample.dirToCoreX(), sample.dirToCoreZ());
        if (dirLen < 0.01) return;

        int rgb = switch (sample.dominantWeather()) {
            case ACID_SQUALL -> 0x354421;
            case SANDSTORM_HABOOB -> 0x8F5A2E;
            case ASHFALL_EMBER -> 0x261E1A;
            case WHITEOUT_BLIZZARD -> 0x9BB0BF;
            case ION_STORM -> 0x1A1842;
            case HAILSTORM -> 0x2D3E40;
            default -> 0x162029;
        };
        int r = (rgb >> 16) & 255;
        int g = (rgb >> 8) & 255;
        int b = rgb & 255;

        float modeAlphaScale = mode == WeatherRenderRouter.PipelineMode.IRIS_ACTIVE ? 0.42f : 0.72f;
        float baseAlpha = (float) Math.min(200.0, 145.0 * ClientWeatherState.smoothIntensity() * modeAlphaScale);
        int bottomA = Math.round(baseAlpha);
        int topA = Math.round(baseAlpha * 0.08f);

        float radius = 190.0f;
        float baseAngle = (float) Math.atan2(sample.dirToCoreZ(), sample.dirToCoreX());
        float halfArc = sample.distToCoreCenter() < 160.0 ? (float) Math.PI : 1.05f;
        float height = 88.0f + (float) (ClientWeatherState.smoothIntensity() * 72.0);
        float bottomY = -12.0f;
        float topY = (float) Math.max(bottomY + height, Math.min(240.0 - cam.y, height));

        for (int i = 0; i < SEG_RING; i++) {
            float t0 = (float) i / SEG_RING;
            float t1 = (float) (i + 1) / SEG_RING;
            float a0 = baseAngle - halfArc + t0 * (halfArc * 2.0f);
            float a1 = baseAngle - halfArc + t1 * (halfArc * 2.0f);
            float edge0 = sample.distToCoreCenter() < 160.0 ? 1.0f : (float) Math.sin(t0 * Math.PI);
            float edge1 = sample.distToCoreCenter() < 160.0 ? 1.0f : (float) Math.sin(t1 * Math.PI);

            float x0 = (float) Math.cos(a0) * radius;
            float z0 = (float) Math.sin(a0) * radius;
            float x1 = (float) Math.cos(a1) * radius;
            float z1 = (float) Math.sin(a1) * radius;
            int ba0 = Math.round(bottomA * edge0);
            int ba1 = Math.round(bottomA * edge1);
            int ta0 = Math.round(topA * edge0);
            int ta1 = Math.round(topA * edge1);

            vc.addVertex(mat, x0, bottomY, z0).setColor(r, g, b, ba0);
            vc.addVertex(mat, x1, bottomY, z1).setColor(r, g, b, ba1);
            vc.addVertex(mat, x1, topY, z1).setColor(r, g, b, ta1);
            vc.addVertex(mat, x0, topY, z0).setColor(r, g, b, ta0);
        }
    }

    private static void renderTelegraphRings(VertexConsumer vc, Matrix4f mat, Vec3 cam) {
        for (int i = 0; i < BoltPool.MAX_TELEGRAPHS; i++) {
            if (!BoltPool.TEL_ACTIVE[i]) continue;
            float t = BoltPool.TEL_AGE[i] / BoltPool.TEL_LIFE[i];
            float rx = (float) (BoltPool.TEL_X[i] - cam.x);
            float ry = (float) (BoltPool.TEL_Y[i] - cam.y);
            float rz = (float) (BoltPool.TEL_Z[i] - cam.z);

            int r = (BoltPool.TEL_RGB[i] >> 16) & 255;
            int g = (BoltPool.TEL_RGB[i] >> 8) & 255;
            int b = BoltPool.TEL_RGB[i] & 255;
            int a = Math.min(255, Math.round((0.45f + 0.55f * t) * 200.0f));
            float outer = Math.max(0.8f, 3.8f * (1.0f - t * 0.72f));
            float inner = Math.max(0.3f, outer - 0.32f);

            int sides = 12;
            for (int s = 0; s < sides; s++) {
                double a0 = (Math.PI * 2.0) * (s / (double) sides);
                double a1 = (Math.PI * 2.0) * ((s + 1) / (double) sides);
                float c0 = (float) Math.cos(a0);
                float s0 = (float) Math.sin(a0);
                float c1 = (float) Math.cos(a1);
                float s1 = (float) Math.sin(a1);
                emitDoubleSidedFlat(vc, mat,
                        rx + c0 * inner, ry, rz + s0 * inner,
                        rx + c0 * outer, ry, rz + s0 * outer,
                        rx + c1 * outer, ry, rz + s1 * outer,
                        rx + c1 * inner, ry, rz + s1 * inner, r, g, b, a);
            }

            float pW = 0.08f + t * 0.14f;
            emitQuad(vc, mat, rx, ry, rz, rx, ry + 18.0f + t * 24.0f, rz, pW, 0.0f, pW, r, g, b, Math.round(a * 0.65f));
        }
    }

    private static void renderGroundGlowDiscs(VertexConsumer vc, Matrix4f mat, Vec3 cam) {
        for (int i = 0; i < BoltPool.MAX_GLOW_DISCS; i++) {
            if (!BoltPool.DISC_ACTIVE[i]) continue;
            float fade = 1.0f - (BoltPool.DISC_AGE[i] / BoltPool.DISC_LIFE[i]);
            float rx = (float) (BoltPool.DISC_X[i] - cam.x);
            float ry = (float) (BoltPool.DISC_Y[i] - cam.y);
            float rz = (float) (BoltPool.DISC_Z[i] - cam.z);

            int r = (BoltPool.DISC_RGB[i] >> 16) & 255;
            int g = (BoltPool.DISC_RGB[i] >> 8) & 255;
            int b = BoltPool.DISC_RGB[i] & 255;
            int a = Math.round(145.0f * fade * fade);
            float rad = 7.5f;
            emitDoubleSidedFlat(vc, mat,
                    rx - rad, ry, rz - rad,
                    rx + rad, ry, rz - rad,
                    rx + rad, ry, rz + rad,
                    rx - rad, ry, rz + rad, r, g, b, a);
        }
    }

    private static void emitDoubleSidedFlat(
            VertexConsumer vc, Matrix4f mat,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            int r, int g, int b, int a
    ) {
        vc.addVertex(mat, x0, y0, z0).setColor(r, g, b, a);
        vc.addVertex(mat, x1, y1, z1).setColor(r, g, b, a);
        vc.addVertex(mat, x2, y2, z2).setColor(r, g, b, a);
        vc.addVertex(mat, x3, y3, z3).setColor(r, g, b, a);
        vc.addVertex(mat, x3, y3, z3).setColor(r, g, b, a);
        vc.addVertex(mat, x2, y2, z2).setColor(r, g, b, a);
        vc.addVertex(mat, x1, y1, z1).setColor(r, g, b, a);
        vc.addVertex(mat, x0, y0, z0).setColor(r, g, b, a);
    }

    private static void emitQuad(
            VertexConsumer vc, Matrix4f mat,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float ox, float oy, float oz,
            int r, int g, int b, int a
    ) {
        vc.addVertex(mat, x0 - ox, y0 - oy, z0 - oz).setColor(r, g, b, a);
        vc.addVertex(mat, x0 + ox, y0 + oy, z0 + oz).setColor(r, g, b, a);
        vc.addVertex(mat, x1 + ox, y1 + oy, z1 + oz).setColor(r, g, b, a);
        vc.addVertex(mat, x1 - ox, y1 - oy, z1 - oz).setColor(r, g, b, a);
    }
}
