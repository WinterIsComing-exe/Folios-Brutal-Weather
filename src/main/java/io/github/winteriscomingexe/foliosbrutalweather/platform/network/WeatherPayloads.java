package io.github.winteriscomingexe.foliosbrutalweather.platform.network;

import io.github.winteriscomingexe.foliosbrutalweather.api.WeatherSnapshot;
import io.github.winteriscomingexe.foliosbrutalweather.core.ModConstants;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.StormCore;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Compact NeoForge 1.21.1 payloads (~50-64 bytes per core, < 1 KB/s bandwidth even at peak chaos).
 */
public final class WeatherPayloads {
    private WeatherPayloads() {
    }

    public record FullWeatherSnapshotPayload(WeatherSnapshot snapshot) implements CustomPacketPayload {
        public static final Type<FullWeatherSnapshotPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(ModConstants.MOD_ID, "full_snapshot"));

        public static final StreamCodec<FriendlyByteBuf, FullWeatherSnapshotPayload> STREAM_CODEC =
                StreamCodec.of(FullWeatherSnapshotPayload::encode, FullWeatherSnapshotPayload::decode);

        private static void encode(FriendlyByteBuf buf, FullWeatherSnapshotPayload payload) {
            WeatherSnapshot s = payload.snapshot();
            buf.writeLong(s.serverTick());
            buf.writeLong(s.activeAccumulatedTicks());
            buf.writeVarInt(s.currentTier());
            buf.writeBoolean(s.inStarterGrace());
            buf.writeLong(s.calmWindowRemainingTicks());
            buf.writeVarInt(s.activeCores().size());
            for (StormCore core : s.activeCores()) {
                writeCore(buf, core);
            }
            buf.writeVarInt(s.forecast().size());
            for (WeatherId id : s.forecast()) {
                buf.writeUtf(id.id(), 64);
            }
        }

        private static FullWeatherSnapshotPayload decode(FriendlyByteBuf buf) {
            long serverTick = buf.readLong();
            long activeTicks = buf.readLong();
            int tier = buf.readVarInt();
            boolean inGrace = buf.readBoolean();
            long calmRemaining = buf.readLong();

            int coreCount = Math.max(0, Math.min(32, buf.readVarInt()));
            List<StormCore> cores = new ArrayList<>(coreCount);
            for (int i = 0; i < coreCount; i++) {
                StormCore c = readCore(buf);
                if (c != null) cores.add(c);
            }

            int forecastCount = Math.max(0, Math.min(8, buf.readVarInt()));
            List<WeatherId> forecast = new ArrayList<>(forecastCount);
            for (int i = 0; i < forecastCount; i++) {
                WeatherId.fromId(buf.readUtf(64)).ifPresent(forecast::add);
            }

            return new FullWeatherSnapshotPayload(new WeatherSnapshot(
                    serverTick, activeTicks, tier, inGrace, calmRemaining, cores, forecast
            ));
        }

        @Override
        public Type<FullWeatherSnapshotPayload> type() {
            return TYPE;
        }
    }

    public record StormCoreDeltaPayload(long serverTick, StormCore core, boolean remove, long removeCoreId)
            implements CustomPacketPayload {
        public static final Type<StormCoreDeltaPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(ModConstants.MOD_ID, "core_delta"));

        public static final StreamCodec<FriendlyByteBuf, StormCoreDeltaPayload> STREAM_CODEC =
                StreamCodec.of(StormCoreDeltaPayload::encode, StormCoreDeltaPayload::decode);

        private static void encode(FriendlyByteBuf buf, StormCoreDeltaPayload payload) {
            buf.writeLong(payload.serverTick());
            buf.writeBoolean(payload.remove());
            if (payload.remove()) {
                buf.writeLong(payload.removeCoreId());
            } else {
                writeCore(buf, payload.core());
            }
        }

        private static StormCoreDeltaPayload decode(FriendlyByteBuf buf) {
            long serverTick = buf.readLong();
            boolean remove = buf.readBoolean();
            if (remove) {
                return new StormCoreDeltaPayload(serverTick, null, true, buf.readLong());
            }
            StormCore core = readCore(buf);
            return new StormCoreDeltaPayload(serverTick, core, false, -1L);
        }

        @Override
        public Type<StormCoreDeltaPayload> type() {
            return TYPE;
        }
    }

    private static void writeCore(FriendlyByteBuf buf, StormCore c) {
        buf.writeLong(c.coreId());
        buf.writeUtf(c.weatherId().id(), 64);
        buf.writeLong(c.seed());
        buf.writeBoolean(c.signatureMoment());
        buf.writeDouble(c.originX());
        buf.writeDouble(c.originZ());
        buf.writeDouble(c.velX());
        buf.writeDouble(c.velZ());
        buf.writeLong(c.birthTick());
        buf.writeLong(c.lifetimeTicks());
        buf.writeDouble(c.coreRadius());
        buf.writeDouble(c.falloffRadius());
        buf.writeDouble(c.headingAngle());
        buf.writeDouble(c.ellipseRatio());
        buf.writeBoolean(c.hasEye());
        buf.writeDouble(c.eyeRatio());
        buf.writeVarInt(c.phaseOverrideOrdinal());
        buf.writeDouble(c.anomalyOverride());
        buf.writeBoolean(c.frozen());
        buf.writeLong(c.frozenTick());
        buf.writeDouble(c.baseIntensity());
        buf.writeLong(c.fastClearStartTick());
    }

    private static StormCore readCore(FriendlyByteBuf buf) {
        long coreId = buf.readLong();
        String rawId = buf.readUtf(64);
        long seed = buf.readLong();
        boolean signature = buf.readBoolean();
        double originX = buf.readDouble();
        double originZ = buf.readDouble();
        double velX = buf.readDouble();
        double velZ = buf.readDouble();
        long birthTick = buf.readLong();
        long lifetime = buf.readLong();
        double coreRadius = buf.readDouble();
        double falloffRadius = buf.readDouble();
        double heading = buf.readDouble();
        double ellipse = buf.readDouble();
        boolean hasEye = buf.readBoolean();
        double eyeRatio = buf.readDouble();
        int phaseOverride = buf.readVarInt();
        double anomalyOverride = buf.readDouble();
        boolean frozen = buf.readBoolean();
        long frozenTick = buf.readLong();
        double baseIntensity = buf.readDouble();
        long fastClear = buf.readLong();

        return WeatherId.fromId(rawId)
                .map(id -> new StormCore(
                        coreId, id, seed, signature,
                        originX, originZ, velX, velZ,
                        birthTick, lifetime,
                        coreRadius, falloffRadius, heading, ellipse,
                        hasEye, eyeRatio, phaseOverride, anomalyOverride,
                        frozen, frozenTick, baseIntensity, fastClear
                ))
                .orElse(null);
    }
}
