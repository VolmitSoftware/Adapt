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
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.event.TickEvent;

/**
 * Forge client hooks of the fidelity runtime. Clientbound frames arrive through {@link ForgeFidelityChannels}; world layers draw
 * through the level renderer mixin.
 */
public final class ForgeClientFidelity {
    private ForgeClientFidelity() {
    }

    public static void register(AdaptClient client) {
        ClientFidelity.init();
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
}
