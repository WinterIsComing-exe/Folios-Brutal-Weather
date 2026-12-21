package io.github.winteriscomingexe.foliosbrutalweather.client.compat;

import io.github.winteriscomingexe.foliosbrutalweather.client.state.ClientWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.CoreSample;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.item.ItemPropertyFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Purely client-side visual needle/time hijack during outdoor Ion Storms.
 * Uses ItemProperties.getProperty(ItemStack, ResourceLocation) per Minecraft 1.20.5+/1.21.1.
 * NEVER touches ItemStack NBT or DataComponents — Lodestone compasses & inventory stay 100% pristine!
 */
public final class IonItemVisuals {
    private static boolean registered = false;

    private IonItemVisuals() {
    }

    public static void register() {
        if (registered) return;
        registered = true;

        ResourceLocation angleKey = ResourceLocation.withDefaultNamespace("angle");
        @SuppressWarnings("deprecation")
        ItemPropertyFunction origCompass = ItemProperties.getProperty(new ItemStack(Items.COMPASS), angleKey);
        if (origCompass != null) {
            ItemProperties.register(Items.COMPASS, angleKey, (stack, level, entity, seed) -> {
                CoreSample sample = ClientWeatherState.currentTarget();
                if (level != null && isIonDisrupting(sample)) {
                    float t = (level.getGameTime() + (seed & 31)) * 0.23f;
                    float wobble = (float) (Math.sin(t) * 0.5 + 0.5 + Math.cos(t * 2.13f) * 0.28);
                    return positiveFrac(wobble);
                }
                return origCompass.call(stack, level, entity, seed);
            });
        }

        ResourceLocation timeKey = ResourceLocation.withDefaultNamespace("time");
        @SuppressWarnings("deprecation")
        ItemPropertyFunction origClock = ItemProperties.getProperty(new ItemStack(Items.CLOCK), timeKey);
        if (origClock != null) {
            ItemProperties.register(Items.CLOCK, timeKey, (stack, level, entity, seed) -> {
                CoreSample sample = ClientWeatherState.currentTarget();
                if (level != null && isIonDisrupting(sample)) {
                    float base = origClock.call(stack, level, entity, seed);
                    float drift = -((level.getGameTime() % 200L) / 40.0f) * (float) sample.anomalyFactor();
                    return positiveFrac(base + drift);
                }
                return origClock.call(stack, level, entity, seed);
            });
        }
    }

    private static boolean isIonDisrupting(CoreSample sample) {
        if (!sample.hasActiveStorm() || sample.inEye()) return false;
        if (ClientWeatherState.localShelter().isDeepIndoor()) return false;
        return (sample.dominantWeather() == WeatherId.ION_STORM || "aurora_fracture".equals(sample.synergyId()))
                && sample.anomalyFactor() >= 0.35;
    }

    private static float positiveFrac(float value) {
        float mod = value % 1.0f;
        return mod < 0.0f ? mod + 1.0f : mod;
    }
}
