package art.arcane.adapt.mod.fidelity.net;

import net.minecraft.server.level.ServerPlayer;

/** The loader's server half of the {@code adapt:fx} and {@code adapt:motion} payloads. */
public interface FidelityChannel {
    FidelityChannel NONE = new FidelityChannel() {
        @Override
        public boolean open(ServerPlayer player, String channel) {
            return false;
        }

        @Override
        public void send(ServerPlayer player, String channel, byte[] frame) {
        }
    };

    /** True when the player's client registered {@code channel}. */
    boolean open(ServerPlayer player, String channel);

    /** Queues one frame on the player's connection, in order with the packets queued around it. */
    void send(ServerPlayer player, String channel, byte[] frame);
}
