package art.arcane.adapt.client;

import art.arcane.adapt.client.assets.ReceivedAssets;
import art.arcane.adapt.client.items.look.MinecraftItemLookPack;
import art.arcane.adapt.client.net.ClientTransport;
import art.arcane.adapt.client.net.MinecraftClientNet;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.ui.MinecraftUiDraw;
import art.arcane.adapt.client.ui.MinecraftUiHost;
import art.arcane.adapt.client.ui.MinecraftUiResources;
import art.arcane.adapt.client.ui.MinecraftUiWorld;
import art.arcane.adapt.mod.AdaptModIdentity;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** This version's Minecraft side of {@link AdaptClient}: key mappings, the HUD layer and the screen host. */
public final class ClientPlatform implements ClientKeys {
    private static ClientPlatform platform;

    private final Map<AdaptKey, KeyMapping> mappings = new EnumMap<>(AdaptKey.class);
    private final MinecraftUiDraw hud = new MinecraftUiDraw();
    private final AdaptClient client;

    /** Builds the binding for a key whose default holds Shift, with the loader's own way of requiring it. */
    @FunctionalInterface
    public interface ShiftKeys {
        KeyMapping create(String name, InputConstants.Key key, String category);
    }

    private ClientPlatform(ClientTransport transport, Path configDirectory, ShiftKeys shiftKeys) {
        String category = "key.categories." + AdaptModIdentity.ID;
        for (AdaptKey key : AdaptKey.values()) {
            InputConstants.Key bound = defaultKey(key);
            mappings.put(key, key.shiftByDefault() ? shiftKeys.create(key.translationKey(), bound, category)
                    : new KeyMapping(key.translationKey(), bound.getType(), bound.getValue(), category));
        }
        client = AdaptClient.initialize(new MinecraftUiHost(), this, MinecraftClientNet.create(transport, configDirectory),
                new MinecraftUiWorld(), (Runnable task) -> Minecraft.getInstance().execute(task));
        client.onTick(MinecraftUiResources.SPRITES::refresh);
        client.onTick(() -> MinecraftItemLookPack.PACK.tick(ReceivedAssets.SHARED));
        JumpKeyReporter jumps = new JumpKeyReporter(client.net());
        client.net().offer(ClientProtocol.JUMPS);
        client.onTickStart(jumps::tick);
    }

    private static InputConstants.Key defaultKey(AdaptKey key) {
        return switch (key) {
            case OPEN_SKILLS -> InputConstants.getKey("key.keyboard.slash");
            case OPEN_HUD_EDITOR, TOGGLE_HUD -> InputConstants.UNKNOWN;
        };
    }

    /** Creates the client once, from the loader's client entry point, with its {@code adapt:ui} transport. */
    public static synchronized AdaptClient start(ClientTransport transport, Path configDirectory, ShiftKeys shiftKeys) {
        if (platform == null) {
            platform = new ClientPlatform(transport, configDirectory, shiftKeys);
        }
        return platform.client;
    }

    public static List<KeyMapping> keyMappings() {
        return List.copyOf(platform.mappings.values());
    }

    public static ResourceLocation hudLayer() {
        return ResourceLocation.tryBuild(AdaptModIdentity.ID, "hud");
    }

    public static void renderHud(GuiGraphics graphics, float tickDelta) {
        ClientPlatform current = platform;
        if (current != null && !ClientHudGate.hidden()) {
            current.client.renderHud(current.hud.bind(graphics), tickDelta);
        }
    }

    @Override
    public void poll(Consumer<AdaptKey> pressed) {
        for (Map.Entry<AdaptKey, KeyMapping> entry : mappings.entrySet()) {
            while (entry.getValue().consumeClick()) {
                pressed.accept(entry.getKey());
            }
        }
    }
}
