package art.arcane.adapt.neoforge.client;

import art.arcane.adapt.client.AdaptClient;
import art.arcane.adapt.client.art.ArtPreview;
import art.arcane.adapt.client.fidelity.ClientFidelity;
import art.arcane.adapt.client.fx.FidelityClientNet;
import art.arcane.adapt.client.fx.FxClient;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.world.WorldLayers;
import art.arcane.adapt.mod.fidelity.net.FidelityPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * NeoForge client hooks of the fidelity runtime: the world render stage, the client tick and the motion sender.
 * Clientbound frames arrive through the handlers {@code NeoForgeFidelityChannels} registered.
 */
public final class NeoForgeClientFidelity {
    private NeoForgeClientFidelity() {
    }

    public static void register(IEventBus modBus, AdaptClient client) {
        ClientFidelity.init();
        if (ArtPreview.enabled()) {
            NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent event) -> event.getDispatcher().register(
                    ArtPreview.command((CommandSourceStack source, String line) -> source.sendSuccess(() -> Component.literal(line), false))));
        }
        FidelityClientNet.sender((byte[] frame) -> {
            ClientPacketListener connection = Minecraft.getInstance().getConnection();
            if (connection == null || !connection.hasChannel(FidelityPayload.MOTION)) {
                return false;
            }
            PacketDistributor.sendToServer(new FidelityPayload(FidelityPayload.MOTION, frame));
            return true;
        });
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> FxClient.tick());
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent event) -> {
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
                Vec3 camera = event.getCamera().getPosition();
                WorldLayers.render(new WorldLayers.Frame(event.getPoseStack(), camera.x, camera.y, camera.z,
                        event.getPartialTick().getGameTimeDeltaPartialTick(false)));
            }
        });
        WorldLayers.hook();
        client.net().offer(FidelityProtocol.MODDED_TIER);
    }
}
