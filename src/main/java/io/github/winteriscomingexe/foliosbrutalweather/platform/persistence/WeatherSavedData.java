package io.github.winteriscomingexe.foliosbrutalweather.platform.persistence;

import io.github.winteriscomingexe.foliosbrutalweather.FoliosBrutalWeather;
import io.github.winteriscomingexe.foliosbrutalweather.core.ModConstants;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.DimensionWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.StormCore;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.List;

/**
 * NeoForge 1.21.1 dimension-scoped SavedData adapter using SavedData.Factory.
 * Defensively recovers from corrupted NBT or removed weather IDs without bricking worlds.
 */
public final class WeatherSavedData extends SavedData {
    private static final String DATA_NAME = ModConstants.MOD_ID + "_state";

    public static final SavedData.Factory<WeatherSavedData> FACTORY =
            new SavedData.Factory<>(WeatherSavedData::new, WeatherSavedData::load);

    private final DimensionWeatherState state;

    public WeatherSavedData() {
        this.state = new DimensionWeatherState(System.nanoTime());
    }

    private WeatherSavedData(DimensionWeatherState state) {
        this.state = state;
    }

    public static WeatherSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public DimensionWeatherState state() {
        return state;
    }

    public void flushDirtyFlag() {
        if (state.consumeDirty()) {
            setDirty();
        }
    }

    public static WeatherSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        DimensionWeatherState state = new DimensionWeatherState(0x5F3759DF1234L);
        try {
            int schema = tag.contains("schemaVersion", Tag.TAG_INT) ? tag.getInt("schemaVersion") : 0;
            if (schema > ModConstants.DATA_SCHEMA_VERSION) {
                FoliosBrutalWeather.LOGGER.warn(
                        "Loaded weather data schema v{} newer than supported v{}; attempting safe load.",
                        schema, ModConstants.DATA_SCHEMA_VERSION
                );
            }

            long activeTicks = tag.getLong("activeAccumulatedTicks");
            long calmRemaining = tag.getLong("calmWindowRemainingTicks");
            int tier = tag.getInt("currentTier");
            int stormsSinceRelief = tag.getInt("stormsSinceLastRelief");
            long nextCoreId = tag.contains("nextCoreId", Tag.TAG_LONG) ? tag.getLong("nextCoreId") : 1L;
            long nextNaturalSpawnActiveTick = tag.contains("nextNaturalSpawnActiveTick", Tag.TAG_LONG)
                    ? tag.getLong("nextNaturalSpawnActiveTick") : activeTicks + 2400L;
            long rngSeed = tag.contains("rngSeed", Tag.TAG_LONG) ? tag.getLong("rngSeed") : 0x5F3759DF1234L;
            boolean lastRain = tag.getBoolean("lastVanillaMirrorRain");
            boolean lastThunder = tag.getBoolean("lastVanillaMirrorThunder");

            List<StormCore> cores = new ArrayList<>();
            if (tag.contains("activeCores", Tag.TAG_LIST)) {
                ListTag coreList = tag.getList("activeCores", Tag.TAG_COMPOUND);
                for (int i = 0; i < coreList.size(); i++) {
                    StormCore c = readCore(coreList.getCompound(i));
                    if (c != null) cores.add(c);
                }
            }

            List<WeatherId> forecast = new ArrayList<>();
            if (tag.contains("forecastQueue", Tag.TAG_LIST)) {
                ListTag fList = tag.getList("forecastQueue", Tag.TAG_STRING);
                for (int i = 0; i < fList.size(); i++) {
                    String raw = fList.getString(i);
                    WeatherId.fromId(raw).ifPresentOrElse(
                            forecast::add,
                            () -> FoliosBrutalWeather.LOGGER.warn("Skipping unknown forecast weather id '{}' from save.", raw)
                    );
                }
            }

            state.restore(activeTicks, calmRemaining, tier, stormsSinceRelief, nextCoreId,
                    nextNaturalSpawnActiveTick, rngSeed,
                    lastRain, lastThunder, cores, forecast);
        } catch (Exception ex) {
            FoliosBrutalWeather.LOGGER.error(
                    "WeatherSavedData failed to parse cleanly; resetting to fresh safe state to protect world.", ex
            );
            return new WeatherSavedData();
        }
        return new WeatherSavedData(state);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("schemaVersion", ModConstants.DATA_SCHEMA_VERSION);
        tag.putLong("activeAccumulatedTicks", state.getActiveAccumulatedTicks());
        tag.putLong("calmWindowRemainingTicks", state.getCalmWindowRemainingTicks());
        tag.putInt("currentTier", state.getCurrentTier());
        tag.putInt("stormsSinceLastRelief", state.getStormsSinceLastRelief());
        tag.putLong("nextCoreId", state.getNextCoreId());
        tag.putLong("nextNaturalSpawnActiveTick", state.getNextNaturalSpawnActiveTick());
        tag.putLong("rngSeed", state.getRngSeed());
        tag.putBoolean("lastVanillaMirrorRain", state.getLastVanillaMirrorRain());
        tag.putBoolean("lastVanillaMirrorThunder", state.getLastVanillaMirrorThunder());

        ListTag coreList = new ListTag();
        for (StormCore c : state.getActiveCores()) {
            coreList.add(writeCore(c));
        }
        tag.put("activeCores", coreList);

        ListTag fList = new ListTag();
        for (WeatherId id : state.getForecastQueue().view()) {
            fList.add(StringTag.valueOf(id.id()));
        }
        tag.put("forecastQueue", fList);
        return tag;
    }

    private static CompoundTag writeCore(StormCore c) {
        CompoundTag t = new CompoundTag();
        t.putLong("coreId", c.coreId());
        t.putString("weatherId", c.weatherId().id());
        t.putLong("seed", c.seed());
        t.putBoolean("signatureMoment", c.signatureMoment());
        t.putDouble("originX", c.originX());
        t.putDouble("originZ", c.originZ());
        t.putDouble("velX", c.velX());
        t.putDouble("velZ", c.velZ());
        t.putLong("birthTick", c.birthTick());
        t.putLong("lifetimeTicks", c.lifetimeTicks());
        t.putDouble("coreRadius", c.coreRadius());
        t.putDouble("falloffRadius", c.falloffRadius());
        t.putDouble("headingAngle", c.headingAngle());
        t.putDouble("ellipseRatio", c.ellipseRatio());
        t.putBoolean("hasEye", c.hasEye());
        t.putDouble("eyeRatio", c.eyeRatio());
        t.putInt("phaseOverrideOrdinal", c.phaseOverrideOrdinal());
        t.putDouble("anomalyOverride", c.anomalyOverride());
        t.putBoolean("frozen", c.frozen());
        t.putLong("frozenTick", c.frozenTick());
        t.putDouble("baseIntensity", c.baseIntensity());
        t.putLong("fastClearStartTick", c.fastClearStartTick());
        return t;
    }

    private static StormCore readCore(CompoundTag t) {
        String rawId = t.getString("weatherId");
        var opt = WeatherId.fromId(rawId);
        if (opt.isEmpty()) {
            FoliosBrutalWeather.LOGGER.warn("Skipping unknown active weather id '{}' from save.", rawId);
            return null;
        }
        return new StormCore(
                t.getLong("coreId"),
                opt.get(),
                t.getLong("seed"),
                t.getBoolean("signatureMoment"),
                t.getDouble("originX"),
                t.getDouble("originZ"),
                t.getDouble("velX"),
                t.getDouble("velZ"),
                t.getLong("birthTick"),
                t.getLong("lifetimeTicks"),
                t.getDouble("coreRadius"),
                t.getDouble("falloffRadius"),
                t.getDouble("headingAngle"),
                t.getDouble("ellipseRatio"),
                t.getBoolean("hasEye"),
                t.getDouble("eyeRatio"),
                t.contains("phaseOverrideOrdinal", Tag.TAG_INT) ? t.getInt("phaseOverrideOrdinal") : -1,
                t.contains("anomalyOverride", Tag.TAG_DOUBLE) ? t.getDouble("anomalyOverride") : -1.0,
                t.getBoolean("frozen"),
                t.getLong("frozenTick"),
                t.contains("baseIntensity", Tag.TAG_DOUBLE) ? t.getDouble("baseIntensity") : 1.0,
                t.contains("fastClearStartTick", Tag.TAG_LONG) ? t.getLong("fastClearStartTick") : -1L
        );
    }
}
