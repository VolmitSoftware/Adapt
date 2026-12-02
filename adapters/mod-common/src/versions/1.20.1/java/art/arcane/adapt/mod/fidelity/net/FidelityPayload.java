package art.arcane.adapt.mod.fidelity.net;

import art.arcane.adapt.client.protocol.fidelity.FidelityCodec;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/** One raw fidelity frame, the same bytes a Bukkit plugin message carries; {@code id} names the channel. */
public record FidelityPayload(ResourceLocation id, byte[] data) {
    public static final ResourceLocation FX_ID = new ResourceLocation(FidelityProtocol.NAMESPACE, FidelityProtocol.FX_PATH);
    public static final ResourceLocation MOTION_ID = new ResourceLocation(FidelityProtocol.NAMESPACE, FidelityProtocol.MOTION_PATH);

    public FidelityPayload {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(data, "data");
    }

    public static ResourceLocation id(String channel) {
        return FidelityProtocol.MOTION_CHANNEL.equals(channel) ? MOTION_ID : FX_ID;
    }

    public static String channel(ResourceLocation id) {
        return MOTION_ID.equals(id) ? FidelityProtocol.MOTION_CHANNEL : FidelityProtocol.FX_CHANNEL;
    }

    public FriendlyByteBuf buffer() {
        return new FriendlyByteBuf(Unpooled.wrappedBuffer(data));
    }

    /** Reads the rest of the buffer as one frame of {@code id}, refusing frames over that channel's limit. */
    public static FidelityPayload read(ResourceLocation id, FriendlyByteBuf buffer, boolean clientbound) {
        int maxBytes = FX_ID.equals(id) ? FidelityCodec.MAX_FX_BYTES
                : clientbound ? FidelityCodec.MAX_MOTION_S2C_BYTES : FidelityCodec.MAX_MOTION_C2S_BYTES;
        int length = buffer.readableBytes();
        if (length > maxBytes) {
            throw new IllegalArgumentException(id + " frame of " + length + " bytes exceeds " + maxBytes);
        }
        byte[] bytes = new byte[length];
        buffer.readBytes(bytes);
        return new FidelityPayload(id, bytes);
    }
}
