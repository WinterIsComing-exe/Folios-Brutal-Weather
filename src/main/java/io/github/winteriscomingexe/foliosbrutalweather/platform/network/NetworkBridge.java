package io.github.winteriscomingexe.foliosbrutalweather.platform.network;

import io.github.winteriscomingexe.foliosbrutalweather.api.WeatherSnapshot;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.StormCore;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.function.Consumer;

/**
 * Registers and dispatches weather payloads with zero direct client-class imports.
 */
public final class NetworkBridge {
    private static final String PROTOCOL_VERSION = "1";

    private static volatile Consumer<WeatherPayloads.FullWeatherSnapshotPayload> fullSnapshotHandler = p -> {};
    private static volatile Consumer<WeatherPayloads.StormCoreDeltaPayload> coreDeltaHandler = p -> {};

    private NetworkBridge() {
    }

    public static void setClientHandlers(
            Consumer<WeatherPayloads.FullWeatherSnapshotPayload> onFull,
            Consumer<WeatherPayloads.StormCoreDeltaPayload> onDelta
    ) {
        fullSnapshotHandler = onFull != null ? onFull : p -> {};
        coreDeltaHandler = onDelta != null ? onDelta : p -> {};
    }

    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL_VERSION);
        registrar.playToClient(
                WeatherPayloads.FullWeatherSnapshotPayload.TYPE,
                WeatherPayloads.FullWeatherSnapshotPayload.STREAM_CODEC,
                NetworkBridge::handleFullSnapshot
        );
        registrar.playToClient(
                WeatherPayloads.StormCoreDeltaPayload.TYPE,
                WeatherPayloads.StormCoreDeltaPayload.STREAM_CODEC,
                NetworkBridge::handleCoreDelta
        );
    }

    private static void handleFullSnapshot(WeatherPayloads.FullWeatherSnapshotPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> fullSnapshotHandler.accept(payload));
    }

    private static void handleCoreDelta(WeatherPayloads.StormCoreDeltaPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> coreDeltaHandler.accept(payload));
    }

    public static void sendFullSnapshot(ServerPlayer player, WeatherSnapshot snapshot) {
        PacketDistributor.sendToPlayer(player, new WeatherPayloads.FullWeatherSnapshotPayload(snapshot));
    }

    public static void broadcastFullSnapshot(ServerLevel level, WeatherSnapshot snapshot) {
        if (!level.players().isEmpty()) {
            PacketDistributor.sendToPlayersInDimension(level, new WeatherPayloads.FullWeatherSnapshotPayload(snapshot));
        }
    }

    public static void broadcastCoreUpsert(ServerLevel level, long serverTick, StormCore core) {
        if (!level.players().isEmpty()) {
            PacketDistributor.sendToPlayersInDimension(level,
                    new WeatherPayloads.StormCoreDeltaPayload(serverTick, core, false, -1L));
        }
    }

    public static void broadcastCoreRemoval(ServerLevel level, long serverTick, long coreId) {
        if (!level.players().isEmpty()) {
            PacketDistributor.sendToPlayersInDimension(level,
                    new WeatherPayloads.StormCoreDeltaPayload(serverTick, null, true, coreId));
        }
    }
}
