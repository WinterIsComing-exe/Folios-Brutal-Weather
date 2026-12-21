package io.github.winteriscomingexe.foliosbrutalweather.platform.lightning;

import io.github.winteriscomingexe.foliosbrutalweather.core.ModConstants;
import io.github.winteriscomingexe.foliosbrutalweather.core.lightning.BoltStyle;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Ultra-compact Tier-1 authoritative strike packets (~32-38 bytes each).
 * Ambient Tier-0 sky bolts send zero network bytes.
 */
public final class StrikePayloads {
    private StrikePayloads() {
    }

    public record StrikeTelegraphPayload(
            double x,
            double y,
            double z,
            int leadTicks,
            boolean invertedPreEcho,
            BoltStyle style,
            long seed
    ) implements CustomPacketPayload {
        public static final Type<StrikeTelegraphPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(ModConstants.MOD_ID, "strike_telegraph"));

        public static final StreamCodec<FriendlyByteBuf, StrikeTelegraphPayload> STREAM_CODEC =
                StreamCodec.of(StrikeTelegraphPayload::encode, StrikeTelegraphPayload::decode);

        private static void encode(FriendlyByteBuf buf, StrikeTelegraphPayload p) {
            buf.writeDouble(p.x());
            buf.writeDouble(p.y());
            buf.writeDouble(p.z());
            buf.writeVarInt(p.leadTicks());
            buf.writeBoolean(p.invertedPreEcho());
            buf.writeVarInt(p.style().ordinal());
            buf.writeLong(p.seed());
        }

        private static StrikeTelegraphPayload decode(FriendlyByteBuf buf) {
            double x = buf.readDouble();
            double y = buf.readDouble();
            double z = buf.readDouble();
            int leadTicks = Math.max(4, Math.min(80, buf.readVarInt()));
            boolean preEcho = buf.readBoolean();
            int ord = buf.readVarInt();
            BoltStyle[] vals = BoltStyle.values();
            BoltStyle style = (ord >= 0 && ord < vals.length) ? vals[ord] : BoltStyle.GROUND_STRIKE;
            long seed = buf.readLong();
            return new StrikeTelegraphPayload(x, y, z, leadTicks, preEcho, style, seed);
        }

        @Override
        public Type<StrikeTelegraphPayload> type() {
            return TYPE;
        }
    }

    public record StrikeImpactPayload(
            double x,
            double y,
            double z,
            float topOffsetY,
            boolean rodRedirected,
            boolean ghostFreeze,
            int lifeTicks,
            BoltStyle style,
            long seed
    ) implements CustomPacketPayload {
        public static final Type<StrikeImpactPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(ModConstants.MOD_ID, "strike_impact"));

        public static final StreamCodec<FriendlyByteBuf, StrikeImpactPayload> STREAM_CODEC =
                StreamCodec.of(StrikeImpactPayload::encode, StrikeImpactPayload::decode);

        private static void encode(FriendlyByteBuf buf, StrikeImpactPayload p) {
            buf.writeDouble(p.x());
            buf.writeDouble(p.y());
            buf.writeDouble(p.z());
            buf.writeFloat(p.topOffsetY());
            buf.writeBoolean(p.rodRedirected());
            buf.writeBoolean(p.ghostFreeze());
            buf.writeVarInt(p.lifeTicks());
            buf.writeVarInt(p.style().ordinal());
            buf.writeLong(p.seed());
        }

        private static StrikeImpactPayload decode(FriendlyByteBuf buf) {
            double x = buf.readDouble();
            double y = buf.readDouble();
            double z = buf.readDouble();
            float topY = buf.readFloat();
            boolean rod = buf.readBoolean();
            boolean ghost = buf.readBoolean();
            int life = Math.max(6, Math.min(120, buf.readVarInt()));
            int ord = buf.readVarInt();
            BoltStyle[] vals = BoltStyle.values();
            BoltStyle style = (ord >= 0 && ord < vals.length) ? vals[ord] : BoltStyle.GROUND_STRIKE;
            long seed = buf.readLong();
            return new StrikeImpactPayload(x, y, z, topY, rod, ghost, life, style, seed);
        }

        @Override
        public Type<StrikeImpactPayload> type() {
            return TYPE;
        }
    }
}
