package art.arcane.adapt.neoforge.client;

import art.arcane.adapt.client.AdaptClient;
import art.arcane.adapt.client.art.ArtPreview;
import art.arcane.adapt.client.fidelity.ClientFidelity;
import art.arcane.adapt.client.fx.FidelityClientNet;
import art.arcane.adapt.client.fx.FxClient;
import art.arcane.adapt.client.fx.SpriteParticle;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.world.WorldLayers;
import art.arcane.adapt.mod.fidelity.net.FidelityClientInbound;
import art.arcane.adapt.mod.fidelity.net.FidelityPayload;
import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.mod.registry.SpriteOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.particle.ParticleResources;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * NeoForge client hooks of the fidelity runtime: the adapt:fx and adapt:motion receivers, the client tick and the
 * motion sender.
 */
public final class NeoForgeClientFidelity {
    private NeoForgeClientFidelity() {
    }

    public static void register(IEventBus modBus, AdaptClient client) {
        ClientFidelity.init();
        modBus.addListener((RegisterEvent event) -> event.register(ClientRegistries.PARTICLE_PROVIDER, ModConversions.identifier(SpriteOptions.ID),
                () -> ParticleResources.instantiateSpriteParticleRegistration(SpriteOptions.TYPE, SpriteParticle.Provider::new)));
        if (ArtPreview.enabled()) {
            NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent event) -> event.getDispatcher().register(
                    ArtPreview.command((CommandSourceStack source, String line) -> source.sendSuccess(() -> Component.literal(line), false))));
        }
        modBus.addListener((RegisterClientPayloadHandlersEvent event) -> {
            event.register(FidelityPayload.FX, (FidelityPayload payload, IPayloadContext context) ->
                    FidelityClientInbound.accept(payload.channel(), payload.data()));
            event.register(FidelityPayload.MOTION, (FidelityPayload payload, IPayloadContext context) ->
                    FidelityClientInbound.accept(payload.channel(), payload.data()));
        });
        FidelityClientNet.sender((byte[] frame) -> {
            ClientPacketListener connection = Minecraft.getInstance().getConnection();
            if (connection == null || !connection.hasChannel(FidelityPayload.MOTION)) {
                return false;
            }
            ClientPacketDistributor.sendToServer(new FidelityPayload(FidelityPayload.MOTION, frame));
            return true;
        });
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> FxClient.tick());
        WorldLayers.hook();
        client.net().offer(FidelityProtocol.MODDED_TIER);
    }
}
