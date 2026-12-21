package io.github.winteriscomingexe.foliosbrutalweather.platform.network;

import io.github.winteriscomingexe.foliosbrutalweather.api.WeatherSnapshot;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.StormCore;
import io.github.winteriscomingexe.foliosbrutalweather.platform.lightning.StrikePayloads;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.function.Consumer;

/**
 * Registers and dispatches weather + Tier-1 strike payloads with zero direct client-class imports.
 */
public final class NetworkBridge {
    private static final String PROTOCOL_VERSION = "2";

    private static volatile Consumer<WeatherPayloads.FullWeatherSnapshotPayload> fullSnapshotHandler = p -> {};
    private static volatile Consumer<WeatherPayloads.StormCoreDeltaPayload> coreDeltaHandler = p -> {};
    private static volatile Consumer<StrikePayloads.StrikeTelegraphPayload> telegraphHandler = p -> {};
    private static volatile Consumer<StrikePayloads.StrikeImpactPayload> impactHandler = p -> {};

    private NetworkBridge() {
    }

    public static void setClientHandlers(
            Consumer<WeatherPayloads.FullWeatherSnapshotPayload> onFull,
            Consumer<WeatherPayloads.StormCoreDeltaPayload> onDelta,
            Consumer<StrikePayloads.StrikeTelegraphPayload> onTelegraph,
            Consumer<StrikePayloads.StrikeImpactPayload> onImpact
    ) {
        fullSnapshotHandler = onFull != null ? onFull : p -> {};
        coreDeltaHandler = onDelta != null ? onDelta : p -> {};
        telegraphHandler = onTelegraph != null ? onTelegraph : p -> {};
        impactHandler = onImpact != null ? onImpact : p -> {};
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
        registrar.playToClient(
                StrikePayloads.StrikeTelegraphPayload.TYPE,
                StrikePayloads.StrikeTelegraphPayload.STREAM_CODEC,
                NetworkBridge::handleTelegraph
        );
        registrar.playToClient(
                StrikePayloads.StrikeImpactPayload.TYPE,
                StrikePayloads.StrikeImpactPayload.STREAM_CODEC,
                NetworkBridge::handleImpact
        );
    }

    private static void handleFullSnapshot(WeatherPayloads.FullWeatherSnapshotPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> fullSnapshotHandler.accept(payload));
    }

    private static void handleCoreDelta(WeatherPayloads.StormCoreDeltaPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> coreDeltaHandler.accept(payload));
    }

    private static void handleTelegraph(StrikePayloads.StrikeTelegraphPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> telegraphHandler.accept(payload));
    }

    private static void handleImpact(StrikePayloads.StrikeImpactPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> impactHandler.accept(payload));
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

    public static void sendStrikeTelegraph(ServerPlayer player, StrikePayloads.StrikeTelegraphPayload payload) {
        PacketDistributor.sendToPlayer(player, payload);
    }

    public static void sendStrikeImpact(ServerPlayer player, StrikePayloads.StrikeImpactPayload payload) {
        PacketDistributor.sendToPlayer(player, payload);
    }
}
