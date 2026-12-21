package io.github.winteriscomingexe.foliosbrutalweather.client.audio;

import io.github.winteriscomingexe.foliosbrutalweather.client.state.ClientWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.platform.config.ClientVisualConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.fml.ModList;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Pause-aware distance-delayed thunder queue, OpenAL voice limiter, and Sound Physics backoff.
 * Uses built-in vanilla events until Phase 5 swaps in custom compressed mono Vorbis banks.
 */
public final class StormAudioEngine {
    private static final int MAX_CLOSE_VOICES_PER_WINDOW = 3;
    private static final int MAX_FAR_VOICES_PER_WINDOW = 2;

    private record DelayedThunder(long fireTick, double x, double y, double z, double distance, boolean preEcho) {}

    private static final List<DelayedThunder> QUEUE = new ArrayList<>();
    private static long voiceWindowTick = -100L;
    private static int closeVoicesUsed = 0;
    private static int farVoicesUsed = 0;
    private static boolean soundPhysicsChecked = false;
    private static boolean soundPhysicsPresent = false;

    private StormAudioEngine() {
    }

    public static void reset() {
        QUEUE.clear();
        closeVoicesUsed = 0;
        farVoicesUsed = 0;
    }

    public static void queueThunder(double x, double y, double z, double distance, long nowTick, boolean preEcho) {
        if (QUEUE.size() >= 24) return;
        long delay = preEcho ? 0L : Math.max(2L, Math.min(70L, Math.round(distance / 18.0)));
        QUEUE.add(new DelayedThunder(nowTick + delay, x, y, z, distance, preEcho));
    }

    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        long now = mc.level.getGameTime();
        if (now - voiceWindowTick >= 16L) {
            voiceWindowTick = now;
            closeVoicesUsed = 0;
            farVoicesUsed = 0;
        }

        Iterator<DelayedThunder> it = QUEUE.iterator();
        while (it.hasNext()) {
            DelayedThunder item = it.next();
            if (now >= item.fireTick()) {
                it.remove();
                playNow(mc, item);
            }
        }
    }

    public static void playTestClip(Minecraft mc, String clip) {
        if (mc.player == null || mc.level == null) return;
        double x = mc.player.getX();
        double y = mc.player.getY();
        double z = mc.player.getZ();
        switch (clip.toLowerCase()) {
            case "close" -> playNow(mc, new DelayedThunder(0L, x, y, z, 18.0, false));
            case "far" -> playNow(mc, new DelayedThunder(0L, x, y, z, 220.0, false));
            case "pre_echo" -> playNow(mc, new DelayedThunder(0L, x, y, z, 40.0, true));
            default -> playNow(mc, new DelayedThunder(0L, x, y, z, 45.0, false));
        }
    }

    private static void playNow(Minecraft mc, DelayedThunder item) {
        if (mc.level == null || mc.player == null) return;
        float master = ClientVisualConfig.WEATHER_VOLUME.get().floatValue();
        if (master <= 0.01f) return;

        // Duck smoothly on death screen so howling storms never blast over the Respawn button.
        if (mc.player != null && mc.player.isDeadOrDying()) {
            master *= 0.20f;
        }

        // Back off manual indoor muffling when Sound Physics Remastered already handles occlusion.
        float shelterScale = (!isSoundPhysicsLoaded() && ClientWeatherState.localShelter().isDeepIndoor())
                ? 0.42f
                : (ClientWeatherState.localShelter().isDryFromVerticalRain() ? 0.72f : 1.0f);

        if (item.preEcho()) {
            if (closeVoicesUsed >= MAX_CLOSE_VOICES_PER_WINDOW) return;
            closeVoicesUsed++;
            mc.getSoundManager().play(SimpleSoundInstance.forUI(
                    SoundEvents.LIGHTNING_BOLT_THUNDER, 0.45f, Math.min(1.0f, 0.55f * master * shelterScale)
            ));
            return;
        }

        if (item.distance() < 60.0) {
            if (closeVoicesUsed >= MAX_CLOSE_VOICES_PER_WINDOW) return;
            closeVoicesUsed++;
            float vol = Math.min(1.0f, 0.90f * master * shelterScale);
            mc.getSoundManager().play(new SimpleSoundInstance(
                    SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.WEATHER,
                    vol, 0.92f + mc.level.random.nextFloat() * 0.22f,
                    mc.level.random, BlockPos.containing(item.x(), item.y(), item.z())
            ));
            mc.getSoundManager().play(new SimpleSoundInstance(
                    SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER,
                    vol * 0.85f, 0.88f + mc.level.random.nextFloat() * 0.16f,
                    mc.level.random, BlockPos.containing(item.x(), item.y(), item.z())
            ));
        } else {
            if (farVoicesUsed >= MAX_FAR_VOICES_PER_WINDOW) return;
            farVoicesUsed++;
            float distFade = (float) Math.max(0.22, 1.0 - item.distance() / 480.0);
            float vol = Math.min(1.0f, 0.75f * distFade * master * shelterScale);
            // Deeper bass pitch on distant thunder mimics real atmospheric high-frequency absorption!
            mc.getSoundManager().play(SimpleSoundInstance.forUI(
                    SoundEvents.LIGHTNING_BOLT_THUNDER, 0.52f + mc.level.random.nextFloat() * 0.18f, vol
            ));
        }
    }

    public static int queuedCount() {
        return QUEUE.size();
    }

    public static int activeVoiceBudgetUsed() {
        return closeVoicesUsed + farVoicesUsed;
    }

    private static boolean isSoundPhysicsLoaded() {
        if (!soundPhysicsChecked) {
            soundPhysicsChecked = true;
            soundPhysicsPresent = ModList.get().isLoaded("sound_physics_remastered");
        }
        return soundPhysicsPresent;
    }
}
