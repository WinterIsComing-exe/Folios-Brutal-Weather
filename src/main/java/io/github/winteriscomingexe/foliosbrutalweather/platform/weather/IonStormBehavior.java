package io.github.winteriscomingexe.foliosbrutalweather.platform.weather;

import io.github.winteriscomingexe.foliosbrutalweather.core.ModConstants;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.CoreSample;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.DimensionWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.platform.events.ShelterEvaluator;
import io.github.winteriscomingexe.foliosbrutalweather.platform.events.WeatherServerManager;
import io.github.winteriscomingexe.foliosbrutalweather.platform.persistence.WeatherSavedData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dedicated Ion Storm server module:
 * - Decaying overcharged hostiles (capped per cluster, expires cleanly ~25s after storm!)
 * - Zero real redstone/lamp block state mutation; zero Create factory corruption
 * - Zero real Compass/Clock NBT mutation (handled purely client-side in IonItemVisuals!)
 */
public final class IonStormBehavior {
    private static final int MAX_OVERCHARGED_PER_CLUSTER = 8;
    private static final long OVERCHARGE_DURATION_TICKS = 500L;

    private static final ResourceLocation OVERCHARGE_SPEED_ID =
            ResourceLocation.fromNamespaceAndPath(ModConstants.MOD_ID, "ion_overcharge_speed");
    private static final AttributeModifier OVERCHARGE_SPEED_MOD =
            new AttributeModifier(OVERCHARGE_SPEED_ID, 0.18, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

    private static final Map<UUID, Long> OVERCHARGED_UNTIL = new ConcurrentHashMap<>();

    private IonStormBehavior() {
    }

    public static void onLevelTickPost(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) {
            return;
        }
        long now = level.getGameTime();
        if (now % 20L != 0L || level.players().isEmpty()) return;

        Iterator<Map.Entry<UUID, Long>> it = OVERCHARGED_UNTIL.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Long> entry = it.next();
            if (now >= entry.getValue()) {
                var entity = level.getEntity(entry.getKey());
                if (entity instanceof Monster mob) removeModifier(mob);
                it.remove();
            }
        }

        DimensionWeatherState state = WeatherSavedData.get(level).state();
        if (state.getActiveCores().isEmpty()) return;

        for (ServerPlayer player : level.players()) {
            CoreSample sample = DimensionWeatherState.evaluateFromCores(
                    state.getActiveCores(), player.getX(), player.getY(), player.getZ(), now,
                    WeatherServerManager.resolveBiomeCategory(level, player.blockPosition())
            );
            boolean activeIon = sample.dominantWeather() == WeatherId.ION_STORM
                    || "aurora_fracture".equals(sample.synergyId());
            if (!activeIon || sample.inEye() || sample.intensity() < 0.45) continue;

            AABB box = player.getBoundingBox().inflate(36.0, 12.0, 36.0);
            List<Monster> monsters = level.getEntitiesOfClass(Monster.class, box);
            int currentCount = 0;
            for (Monster mob : monsters) {
                AttributeInstance attr = mob.getAttribute(Attributes.MOVEMENT_SPEED);
                if (attr != null && attr.hasModifier(OVERCHARGE_SPEED_ID)) currentCount++;
            }

            for (Monster mob : monsters) {
                if (currentCount >= MAX_OVERCHARGED_PER_CLUSTER) break;
                AttributeInstance attr = mob.getAttribute(Attributes.MOVEMENT_SPEED);
                if (attr == null || attr.hasModifier(OVERCHARGE_SPEED_ID)) continue;
                if (ShelterEvaluator.evaluate(level, mob).isDryFromVerticalRain()) continue;

                attr.addTransientModifier(OVERCHARGE_SPEED_MOD);
                OVERCHARGED_UNTIL.put(mob.getUUID(), now + OVERCHARGE_DURATION_TICKS);
                currentCount++;
            }
        }
    }

    private static void removeModifier(Monster mob) {
        AttributeInstance attr = mob.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr != null && attr.hasModifier(OVERCHARGE_SPEED_ID)) attr.removeModifier(OVERCHARGE_SPEED_ID);
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        OVERCHARGED_UNTIL.clear();
    }
}
