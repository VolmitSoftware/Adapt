package art.arcane.adapt.fabric.client;

import art.arcane.adapt.client.AdaptClient;
import art.arcane.adapt.client.fidelity.ClientFidelity;
import art.arcane.adapt.client.fx.FidelityClientNet;
import art.arcane.adapt.client.fx.FxClient;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.world.WorldLayers;
import art.arcane.adapt.mod.fidelity.net.FidelityClientInbound;
import art.arcane.adapt.mod.fidelity.net.FidelityPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Fabric client hooks of the fidelity runtime: the world render stage and the adapt:fx and adapt:motion receivers. */
public final class FabricClientFidelity {
    private FabricClientFidelity() {
    }

    public static void register(AdaptClient client) {
        ClientFidelity.init();
        FabricArtCommand.register();
        receive(FidelityPayload.FX_ID);
        receive(FidelityPayload.MOTION_ID);
        FidelityClientNet.sender((byte[] frame) -> {
            if (Minecraft.getInstance().getConnection() == null || !ClientPlayNetworking.canSend(FidelityPayload.MOTION_ID)) {
                return false;
            }
            ClientPlayNetworking.send(FidelityPayload.MOTION_ID, new FidelityPayload(FidelityPayload.MOTION_ID, frame).buffer());
            return true;
        });
        ClientTickEvents.END_CLIENT_TICK.register((Minecraft minecraft) -> FxClient.tick());
        WorldRenderEvents.AFTER_TRANSLUCENT.register((WorldRenderContext context) -> {
            Vec3 camera = context.camera().getPosition();
            WorldLayers.render(new WorldLayers.Frame(context.matrixStack(), camera.x, camera.y, camera.z, context.tickDelta()));
        });
        WorldLayers.hook();
        client.net().offer(FidelityProtocol.MODDED_TIER);
    }

    private static void receive(ResourceLocation id) {
        ClientPlayNetworking.registerGlobalReceiver(id, (Minecraft minecraft, ClientPacketListener handler, FriendlyByteBuf buffer,
                PacketSender sender) -> FidelityClientInbound.accept(FidelityPayload.channel(id), FidelityPayload.read(id, buffer, true).data()));
    }
}
