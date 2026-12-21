package io.github.winteriscomingexe.foliosbrutalweather.client.render.atmosphere;

import io.github.winteriscomingexe.foliosbrutalweather.client.state.ClientWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.client.state.MediumTimeController;
import io.github.winteriscomingexe.foliosbrutalweather.client.state.RoofHeightCache;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;
import io.github.winteriscomingexe.foliosbrutalweather.core.hazard.MaterialStability;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.CoreSample;
import io.github.winteriscomingexe.foliosbrutalweather.platform.config.ClientVisualConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ViewportEvent;

import java.util.Random;

/**
 * Client visuals & grouped acoustics for all 5 Signature Brutal Weathers:
 * - Symmetric Sandstorm lateral push (zero LAN rubberbanding!)
 * - Grouped per-material Hail roof percussion (zero OpenAL starvation!)
 * - Rising Sulfuric green vapor wisps off exposed puddles/stone
 * - Ashfall->Rain steam cancel puffs
 * - Outdoor Ion sparks off iron bars/rods/lamps (zero block-state writes!)
 */
public final class BrutalClientEffects {
    private static final Random RNG = new Random(0xF01105L);
    private static long lastHailAudioTick = -100L;

    private BrutalClientEffects() {
    }

    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        CoreSample sample = ClientWeatherState.currentTarget();
        if (!sample.hasActiveStorm() || sample.inEye()) return;

        long now = mc.level.getGameTime();
        WeatherId weather = sample.dominantWeather();

        if (weather == WeatherId.SANDSTORM_HABOOB) {
            applySymmetricWindPush(mc, sample);
        } else if (weather == WeatherId.HAILSTORM) {
            tickHailPercussion(mc, sample, now);
        } else if (weather == WeatherId.ACID_SQUALL || "corrosive_tempest".equals(sample.synergyId())) {
            if (now % 3L == 0L) spawnAcidVapors(mc, sample);
        } else if (weather == WeatherId.ION_STORM || "aurora_fracture".equals(sample.synergyId())) {
            if (now % 4L == 0L) spawnIonOutdoorSparks(mc);
        }

        if ("rain_cancels_ash".equals(sample.synergyId()) && now % 3L == 0L) {
            spawnSteamCancelPuffs(mc);
        }
    }

    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.screen != null) return;
        CoreSample sample = ClientWeatherState.currentTarget();
        if (!sample.hasActiveStorm() || sample.inEye() || sample.intensity() < 0.30) return;

        double comfort = ClientVisualConfig.CAMERA_SHAKE_SCALE.get();
        if (comfort <= 0.0) return;
        double indoorScale = ClientWeatherState.localShelter().isDeepIndoor() ? 0.15 : 1.0;
        double t = mc.level.getGameTime() + event.getPartialTick();
        float impulse = (float) ((Math.sin(t * 0.47) * 0.65 + Math.sin(t * 0.83) * 0.35)
                * comfort * indoorScale * sample.intensity());
        event.setRoll(event.getRoll() + impulse * 0.42f);
        event.setPitch(event.getPitch() + impulse * 0.16f);
    }

    private static void applySymmetricWindPush(Minecraft mc, CoreSample sample) {
        var player = mc.player;
        if (player == null || player.isCreative() || player.isSpectator() || player.isPassenger()
                || player.onClimbable() || player.getAbilities().flying || player.isFallFlying()) {
            return;
        }
        if (sample.intensity() < 0.45 || ClientWeatherState.localShelter().isDryFromVerticalRain()) return;

        Vec3 look = player.getLookAngle();
        double windSpeed = Math.hypot(sample.windX(), sample.windZ());
        if (windSpeed < 0.05) return;
        double dotIntoWind = (look.x * -sample.windX() + look.z * -sample.windZ()) / windSpeed;
        boolean bracing = player.isBlocking() && dotIntoWind > 0.35;

        double scale = MaterialStability.windBraceScale(player.isShiftKeyDown(), player.onClimbable(), bracing);
        double push = 0.032 * scale * sample.intensity();
        player.push(sample.windX() * push, 0.0, sample.windZ() * push);
    }

    private static void tickHailPercussion(Minecraft mc, CoreSample sample, long now) {
        if (sample.intensity() < 0.35 || MediumTimeController.isSuspended()) return;
        float master = ClientVisualConfig.WEATHER_VOLUME.get().floatValue();
        if (master <= 0.02f) return;

        long interval = sample.intensity() > 0.72 ? 5L : 9L;
        if (now - lastHailAudioTick < interval) return;
        lastHailAudioTick = now;

        boolean indoors = ClientWeatherState.localShelter().isDryFromVerticalRain();
        var sound = indoors ? SoundEvents.STONE_HIT : SoundEvents.GLASS_HIT;
        float volume = Math.min(0.65f, (indoors ? 0.38f : 0.25f) * master * (float) sample.intensity());
        float pitch = (indoors ? 0.72f : 1.15f) + RNG.nextFloat() * 0.28f;
        mc.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    private static void spawnAcidVapors(Minecraft mc, CoreSample sample) {
        BlockPos playerPos = mc.player.blockPosition();
        int count = sample.anomalyFactor() >= 0.65 ? 5 : 3;
        for (int i = 0; i < count; i++) {
            int x = playerPos.getX() + RNG.nextInt(19) - 9;
            int z = playerPos.getZ() + RNG.nextInt(19) - 9;
            int y = RoofHeightCache.getSurfaceY(mc.level, x, z);
            if (Math.abs(y - playerPos.getY()) > 14) continue;
            double verticalSpeed = sample.anomalyFactor() >= 0.65 ? 0.08 : 0.03;
            mc.level.addParticle(ParticleTypes.SPORE_BLOSSOM_AIR, x + 0.5, y + 0.05, z + 0.5,
                    0.0, verticalSpeed, 0.0);
        }
    }

    private static void spawnIonOutdoorSparks(Minecraft mc) {
        BlockPos playerPos = mc.player.blockPosition();
        for (int i = 0; i < 6; i++) {
            int x = playerPos.getX() + RNG.nextInt(19) - 9;
            int y = playerPos.getY() + RNG.nextInt(9) - 4;
            int z = playerPos.getZ() + RNG.nextInt(19) - 9;
            BlockPos pos = new BlockPos(x, y, z);
            if (y < RoofHeightCache.getSurfaceY(mc.level, x, z) - 2) continue;
            BlockState state = mc.level.getBlockState(pos);
            if (state.is(Blocks.LIGHTNING_ROD) || state.is(Blocks.IRON_BARS)
                    || state.is(Blocks.REDSTONE_LAMP) || state.is(Blocks.LANTERN)) {
                mc.level.addParticle(ParticleTypes.ELECTRIC_SPARK,
                        x + 0.25 + RNG.nextDouble() * 0.5,
                        y + 0.5 + RNG.nextDouble() * 0.4,
                        z + 0.25 + RNG.nextDouble() * 0.5,
                        (RNG.nextDouble() - 0.5) * 0.08, 0.05,
                        (RNG.nextDouble() - 0.5) * 0.08);
            }
        }
    }

    private static void spawnSteamCancelPuffs(Minecraft mc) {
        BlockPos playerPos = mc.player.blockPosition();
        for (int i = 0; i < 3; i++) {
            int x = playerPos.getX() + RNG.nextInt(17) - 8;
            int z = playerPos.getZ() + RNG.nextInt(17) - 8;
            int y = RoofHeightCache.getSurfaceY(mc.level, x, z);
            if (Math.abs(y - playerPos.getY()) > 12) continue;
            mc.level.addParticle(ParticleTypes.CLOUD, x + 0.5, y + 0.1, z + 0.5, 0.0, 0.07, 0.0);
        }
    }
}
