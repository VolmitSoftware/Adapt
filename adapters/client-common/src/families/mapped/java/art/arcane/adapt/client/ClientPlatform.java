package art.arcane.adapt.client;

import art.arcane.adapt.mod.mixin.fidelity.client.ItemPropertiesInvoker;
import art.arcane.adapt.mod.registry.ModContent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import art.arcane.adapt.client.assets.ReceivedAssets;
import art.arcane.adapt.client.input.BindingKeys;
import art.arcane.adapt.client.items.look.MinecraftItemLookPack;
import art.arcane.adapt.client.net.ClientTransport;
import art.arcane.adapt.client.net.MinecraftClientNet;
import art.arcane.adapt.client.marks.MarkHud;
import art.arcane.adapt.client.screenfx.ScreenClient;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.ui.MinecraftUiDraw;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.MinecraftUiHost;
import art.arcane.adapt.client.ui.MinecraftUiResources;
import art.arcane.adapt.client.ui.MinecraftUiWorld;
import art.arcane.adapt.mod.AdaptModIdentity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.nio.file.Path;
import java.util.function.Consumer;

/** This version's Minecraft side of {@link AdaptClient}: the client keys, the HUD layer and the screen host. */
public final class ClientPlatform implements ClientKeys {
    private static ClientPlatform platform;

    private final MinecraftUiDraw hud = new MinecraftUiDraw();
    private final AdaptClient client;
    private boolean shieldsRaised;

    private ClientPlatform(ClientTransport transport, Path configDirectory) {
        client = AdaptClient.initialize(new MinecraftUiHost(), this, MinecraftClientNet.create(transport, configDirectory),
                new MinecraftUiWorld(), (Runnable task) -> Minecraft.getInstance().execute(task));
        client.onTick(MinecraftUiResources.SPRITES::refresh);
        client.onTick(() -> MinecraftItemLookPack.PACK.tick(ReceivedAssets.SHARED));
        JumpKeyReporter jumps = new JumpKeyReporter(client.net());
        client.net().offer(ClientProtocol.JUMPS);
        client.onTickStart(jumps::tick);
        client.onTick(this::raiseShields);
    }

    /**
     * Adapt's shields lift like the vanilla one: vanilla gives the {@code blocking} model predicate to its shield only.
     * Runs on the first client tick, once every loader has registered the items.
     */
    private void raiseShields() {
        if (shieldsRaised) {
            return;
        }
        shieldsRaised = true;
        ResourceLocation blocking = ResourceLocation.tryBuild("minecraft", "blocking");
        for (Item item : ModContent.items().values()) {
            if (item instanceof ShieldItem) {
                ItemPropertiesInvoker.adapt$register(item, blocking, (ItemStack stack, ClientLevel level, LivingEntity entity, int seed) ->
                        entity != null && entity.isUsingItem() && entity.getUseItem() == stack ? 1.0F : 0.0F);
            }
        }
    }

    /** Creates the client once, from the loader's client entry point, with its {@code adapt:ui} transport. */
    public static synchronized AdaptClient start(ClientTransport transport, Path configDirectory) {
        if (platform == null) {
            platform = new ClientPlatform(transport, configDirectory);
        }
        return platform.client;
    }

    public static ResourceLocation hudLayer() {
        return ResourceLocation.tryBuild(AdaptModIdentity.ID, "hud");
    }

    /** The layer of the screen effects, registered under the hotbar and status bars. */
    public static ResourceLocation screenEffectsLayer() {
        return ResourceLocation.tryBuild(AdaptModIdentity.ID, "screen_effects");
    }

    public static void renderScreenEffects(GuiGraphics graphics) {
        ClientPlatform current = platform;
        if (current != null) {
            ScreenClient.renderEffects(current.hud.bind(graphics));
        }
    }

    public static void renderHud(GuiGraphics graphics, float tickDelta) {
        ClientPlatform current = platform;
        if (current == null) {
            return;
        }
        UiDraw draw = current.hud.bind(graphics);
        ScreenClient.renderHud(draw);
        MarkHud.render(draw, current.client.world(), tickDelta);
        if (!ClientHudGate.hidden()) {
            current.client.renderHud(draw, tickDelta);
        }
    }

    /** Presses of the client's own keys, read through their bindings. */
    @Override
    public void poll(Consumer<AdaptKey> pressed) {
        for (AdaptKey key : AdaptKey.values()) {
            if (BindingKeys.pressed(key.id())) {
                pressed.accept(key);
            }
        }
    }
}
