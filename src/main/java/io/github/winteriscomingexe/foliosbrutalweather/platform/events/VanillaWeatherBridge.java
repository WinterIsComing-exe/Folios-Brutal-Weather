package io.github.winteriscomingexe.foliosbrutalweather.platform.events;

import io.github.winteriscomingexe.foliosbrutalweather.core.state.CoreSample;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.DimensionWeatherState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.ServerLevelData;

/**
 * Mirrors our storm state OUT to vanilla rain/thunder flags without ever modifying the saved
 * doWeatherCycle gamerule on disk — so uninstalling cleanly restores vanilla weather control.
 */
public final class VanillaWeatherBridge {
    private static final int KEEP_ALIVE_TICKS = 12000;
    private static final int REFRESH_THRESHOLD = 4000;

    private VanillaWeatherBridge() {
    }

    public static void syncMirror(ServerLevel level, DimensionWeatherState state, long gameTick) {
        if (!(level.getLevelData() instanceof ServerLevelData sld)) {
            return;
        }

        boolean wantRain = false;
        boolean wantThunder = false;
        for (ServerPlayer player : level.players()) {
            CoreSample sample = DimensionWeatherState.evaluateFromCores(
                    state.getActiveCores(), player.getX(), player.getY(), player.getZ(), gameTick,
                    WeatherServerManager.resolveBiomeCategory(level, player.blockPosition())
            );
            if (sample.intensity() >= 0.20) {
                wantRain |= sample.dominantWeather().mirrorsVanillaRain();
                wantThunder |= sample.dominantWeather().mirrorsVanillaThunder() && sample.intensity() >= 0.35;
            }
        }

        boolean changed = (sld.isRaining() != wantRain) || (sld.isThundering() != wantThunder);
        if (wantRain) {
            if (changed || sld.getRainTime() < REFRESH_THRESHOLD) {
                sld.setClearWeatherTime(0);
                sld.setRaining(true);
                sld.setRainTime(KEEP_ALIVE_TICKS);
            }
            if (wantThunder) {
                if (changed || sld.getThunderTime() < REFRESH_THRESHOLD) {
                    sld.setThundering(true);
                    sld.setThunderTime(KEEP_ALIVE_TICKS);
                }
            } else if (sld.isThundering() || sld.getThunderTime() < REFRESH_THRESHOLD) {
                sld.setThundering(false);
                sld.setThunderTime(KEEP_ALIVE_TICKS);
            }
        } else {
            if (changed || sld.getClearWeatherTime() < REFRESH_THRESHOLD) {
                sld.setRaining(false);
                sld.setThundering(false);
                sld.setClearWeatherTime(KEEP_ALIVE_TICKS);
                sld.setRainTime(0);
                sld.setThunderTime(0);
            }
        }

        state.setVanillaMirror(wantRain, wantThunder);
    }
}
