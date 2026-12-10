package art.arcane.adapt.forge.client;

import art.arcane.adapt.client.AdaptClient;
import art.arcane.adapt.client.art.ArtPreview;
import art.arcane.adapt.client.fidelity.ClientFidelity;
import art.arcane.adapt.client.fx.FidelityClientNet;
import art.arcane.adapt.client.fx.FxClient;
import art.arcane.adapt.client.fx.SpriteParticle;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.world.WorldLayers;
import art.arcane.adapt.forge.ForgeFidelityChannels;
import art.arcane.adapt.mod.registry.SpriteOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketProcessor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketType;
import net.minecraft.network.protocol.common.ClientCommonPacketListener;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.CommonPacketTypes;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.event.TickEvent;

import java.util.concurrent.RejectedExecutionException;

/**
 * Forge client hooks of the fidelity runtime. Clientbound frames arrive through {@link ForgeFidelityChannels}; world layers draw
 * through the level renderer mixin.
 */
public final class ForgeClientFidelity {
    private ForgeClientFidelity() {
    }

    public static void register(AdaptClient client) {
        ClientFidelity.init();
        ForgeFidelityChannels.orderedHeaders(ForgeClientFidelity::orderHeader);
        RegisterParticleProvidersEvent.BUS.addListener((RegisterParticleProvidersEvent event) ->
                event.registerSpriteSet(SpriteOptions.TYPE, SpriteParticle.Provider::new));
        if (ArtPreview.enabled()) {
            RegisterClientCommandsEvent.BUS.addListener((RegisterClientCommandsEvent event) -> event.getDispatcher().register(
                    ArtPreview.command((CommandSourceStack source, String line) -> source.sendSuccess(() -> Component.literal(line), false))));
        }
        FidelityClientNet.sender((byte[] frame) -> {
            ClientPacketListener listener = Minecraft.getInstance().getConnection();
            return listener != null && ForgeFidelityChannels.sendToServer(listener.getConnection(), frame);
        });
        TickEvent.ClientTickEvent.Post.BUS.addListener((TickEvent.ClientTickEvent.Post event) -> FxClient.tick());
        WorldLayers.hook();
        client.net().offer(FidelityProtocol.MODDED_TIER);
    }

    private static void orderHeader(Connection connection, Runnable task) {
        if (!(connection.getPacketListener() instanceof ClientPacketListener listener)) {
            return;
        }
        PacketProcessor packets = Minecraft.getInstance().packetProcessor();
        HeaderDelivery delivery = new HeaderDelivery(task);
        if (packets.isSameThread()) {
            delivery.handle(listener);
        } else {
            try {
                packets.scheduleIfPossible(listener, delivery);
            } catch (RejectedExecutionException closing) {
                // The packet queue closed during disconnect.
            }
        }
    }

    private record HeaderDelivery(Runnable task) implements Packet<ClientCommonPacketListener> {
        @Override
        public PacketType<ClientboundCustomPayloadPacket> type() {
            return CommonPacketTypes.CLIENTBOUND_CUSTOM_PAYLOAD;
        }

        @Override
        public void handle(ClientCommonPacketListener listener) {
            if (Minecraft.getInstance().getConnection() == listener) {
                task.run();
            }
        }
    }
}
