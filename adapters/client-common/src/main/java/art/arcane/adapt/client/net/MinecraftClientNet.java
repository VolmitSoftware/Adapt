package art.arcane.adapt.client.net;

import art.arcane.adapt.client.assets.MinecraftAssetTextures;
import art.arcane.adapt.client.assets.ReceivedAssets;
import art.arcane.adapt.client.config.ClientConfig;
import art.arcane.adapt.client.link.ClientRefusal;
import art.arcane.adapt.client.link.LocalBuild;
import art.arcane.adapt.client.protocol.BuildStamp;
import art.arcane.adapt.mod.AdaptModIdentity;
import art.arcane.adapt.mod.network.UiClientInbound;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;

/** Builds the {@link ClientNet} of a running client and routes the loaders' inbound frames to it. */
public final class MinecraftClientNet {
    private MinecraftClientNet() {
    }

    /** Loads {@code adapt-client.json} from {@code configDirectory}; frames arriving off the client thread hop onto it in order. */
    public static ClientNet create(ClientTransport transport, Path configDirectory) {
        ClientNet net = new ClientNet(transport, ClientConfig.load(configDirectory.resolve(ClientConfig.FILE_NAME)),
                () -> LocalBuild.stamp(AdaptModIdentity.VERSION, AdaptModIdentity.LOADER, AdaptModIdentity.MINECRAFT_TARGET),
                MinecraftClientNet::disconnect);
        ReceivedAssets.SHARED.textures(new MinecraftAssetTextures());
        net.install(net.sinks().withAssets(ReceivedAssets.SHARED));
        UiClientInbound.handler((byte[] frame) -> {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.isSameThread()) {
                net.receive(frame);
            } else {
                minecraft.execute(() -> net.receive(frame));
            }
        });
        return net;
    }

    private static void disconnect(ClientRefusal refusal) {
        ClientPacketListener listener = Minecraft.getInstance().getConnection();
        if (listener != null) {
            listener.getConnection().disconnect(message(refusal));
        }
    }

    private static Component message(ClientRefusal refusal) {
        BuildStamp server = refusal.server();
        BuildStamp client = refusal.client();
        return switch (refusal.kind()) {
            case CONTENT -> Component.translatable("adapt.client.required.content", String.join(", ", refusal.namespaces()));
            default -> Component.translatable("adapt.client.required.mismatch", server.adaptVersion(), server.buildId(),
                    client == null ? "" : client.adaptVersion(), client == null ? "" : client.buildId());
        };
    }
}
