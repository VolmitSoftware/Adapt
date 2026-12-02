package art.arcane.adapt.forge.client;

import art.arcane.adapt.client.AdaptClient;
import art.arcane.adapt.client.art.ArtPreview;
import art.arcane.adapt.client.fidelity.ClientFidelity;
import art.arcane.adapt.client.fx.FidelityClientNet;
import art.arcane.adapt.client.fx.FxClient;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.world.WorldLayers;
import art.arcane.adapt.forge.ForgeFidelityChannels;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

/** Forge client hooks of the fidelity runtime: the world render stage, the client tick and the motion sender. */
public final class ForgeClientFidelity {
    private ForgeClientFidelity() {
    }

    public static void register(AdaptClient client) {
        ClientFidelity.init();
        if (ArtPreview.enabled()) {
            MinecraftForge.EVENT_BUS.addListener((RegisterClientCommandsEvent event) -> event.getDispatcher().register(
                    ArtPreview.command((CommandSourceStack source, String line) -> source.sendSuccess(() -> Component.literal(line), false))));
        }
        FidelityClientNet.sender((byte[] frame) -> {
            ClientPacketListener listener = Minecraft.getInstance().getConnection();
            return listener != null && ForgeFidelityChannels.sendToServer(listener.getConnection(), frame);
        });
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent.Post event) -> FxClient.tick());
        MinecraftForge.EVENT_BUS.addListener((RenderLevelStageEvent event) -> {
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
                Vec3 camera = event.getCamera().getPosition();
                PoseStack pose = new PoseStack();
                pose.mulPose(event.getPoseStack());
                WorldLayers.render(new WorldLayers.Frame(pose, camera.x, camera.y, camera.z, event.getPartialTick()));
            }
        });
        WorldLayers.hook();
        client.net().offer(FidelityProtocol.MODDED_TIER);
    }
}
