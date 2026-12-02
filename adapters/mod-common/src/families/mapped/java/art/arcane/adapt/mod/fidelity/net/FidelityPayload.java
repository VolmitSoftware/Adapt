package art.arcane.adapt.mod.fidelity.net;

import art.arcane.adapt.client.protocol.fidelity.FidelityCodec;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/** One raw fidelity frame, the same bytes a Bukkit plugin message carries; {@code type} names the channel. */
public record FidelityPayload(Type<FidelityPayload> type, byte[] data) implements CustomPacketPayload {
    public static final ResourceLocation FX_ID = ResourceLocation.fromNamespaceAndPath(FidelityProtocol.NAMESPACE, FidelityProtocol.FX_PATH);
    public static final ResourceLocation MOTION_ID = ResourceLocation.fromNamespaceAndPath(FidelityProtocol.NAMESPACE, FidelityProtocol.MOTION_PATH);
    public static final Type<FidelityPayload> FX = new Type<>(FX_ID);
    public static final Type<FidelityPayload> MOTION = new Type<>(MOTION_ID);
    public static final StreamCodec<FriendlyByteBuf, FidelityPayload> FX_CODEC = codec(FX, FidelityCodec.MAX_FX_BYTES);
    public static final StreamCodec<FriendlyByteBuf, FidelityPayload> MOTION_CLIENTBOUND_CODEC = codec(MOTION, FidelityCodec.MAX_MOTION_S2C_BYTES);
    public static final StreamCodec<FriendlyByteBuf, FidelityPayload> MOTION_SERVERBOUND_CODEC = codec(MOTION, FidelityCodec.MAX_MOTION_C2S_BYTES);

    public FidelityPayload {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(data, "data");
    }

    public static Type<FidelityPayload> type(String channel) {
        return FidelityProtocol.MOTION_CHANNEL.equals(channel) ? MOTION : FX;
    }

    public String channel() {
        return type == MOTION ? FidelityProtocol.MOTION_CHANNEL : FidelityProtocol.FX_CHANNEL;
    }

    private static StreamCodec<FriendlyByteBuf, FidelityPayload> codec(Type<FidelityPayload> type, int maxBytes) {
        return CustomPacketPayload.codec((FidelityPayload payload, FriendlyByteBuf buffer) -> buffer.writeBytes(payload.data()),
                (FriendlyByteBuf buffer) -> {
                    int length = buffer.readableBytes();
                    if (length > maxBytes) {
                        throw new IllegalArgumentException(type.id() + " frame of " + length + " bytes exceeds " + maxBytes);
                    }
                    byte[] bytes = new byte[length];
                    buffer.readBytes(bytes);
                    return new FidelityPayload(type, bytes);
                });
    }
}
