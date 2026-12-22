package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.world.UseTimePort;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.mod.fidelity.state.ClientStates;
import art.arcane.adapt.mod.fidelity.state.PlayerWindows;
import art.arcane.adapt.mod.mixin.fidelity.UseItemAccess;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.UseEffects;

/** Item use speed on the server tick countdown, mirrored to the player's client so draws and releases line up. */
public final class ModUseTimePort implements UseTimePort {
    private static final double MAX_FACTOR = 20.0D;

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean scale(PlayerRef player, Id item, double factor, int ticks) {
        if (player == null || !player.isOnline() || !Double.isFinite(factor) || factor <= 0.0D) {
            return false;
        }
        double clamped = Math.min(MAX_FACTOR, factor);
        ServerPlayer handle = ModRefs.player(player);
        PlayerWindows.SERVER.open(player.uuid(), ClientStates.useKind(item), clamped, item, handle.tickCount, ticks);
        FxArgs.Builder args = FxArgs.builder().number(ClientStates.FACTOR, clamped).number(ClientStates.TICKS, ticks);
        if (item != null) {
            args.text(ClientStates.ITEM, item.toString());
        }
        send(player, new FxFrame.ClientState(ClientStates.USE_TIME, args.build()));
        return true;
    }

    @Override
    public double factor(PlayerRef player, Id item) {
        if (player == null || !player.isOnline()) {
            return 1.0D;
        }
        int now = ModRefs.player(player).tickCount;
        PlayerWindows.Window window = PlayerWindows.SERVER.get(player.uuid(), ClientStates.useKind(item), now);
        if (window == null) {
            window = PlayerWindows.SERVER.get(player.uuid(), ClientStates.USE_TIME, now);
        }
        return window == null ? 1.0D : window.factor();
    }

    @Override
    public void clear(PlayerRef player) {
        if (player == null) {
            return;
        }
        PlayerWindows.SERVER.closeAll(player.uuid(), ClientStates.USE_TIME);
        send(player, new FxFrame.ClientState(ClientStates.USE_TIME_CLEAR, FxArgs.EMPTY));
    }

    /** Moves the active use's countdown; the client keeps its own and settles on release. */
    @Override
    public boolean setUseRemaining(PlayerRef player, int ticks) {
        if (player == null || !player.isOnline()) {
            return false;
        }
        ServerPlayer handle = ModRefs.player(player);
        if (!handle.isUsingItem()) {
            return false;
        }
        ((UseItemAccess) handle).adapt$setUseItemRemaining(Math.max(1, ticks));
        return true;
    }

    @Override
    public boolean stampUseEffects(ItemRef item, double speedMultiplier, boolean canSprint) {
        if (item == null || item.isEmpty() || !Double.isFinite(speedMultiplier)) {
            return false;
        }
        ItemStack stack = ModRefs.item(item);
        UseEffects current = stack.get(DataComponents.USE_EFFECTS);
        boolean vibrations = current == null || current.interactVibrations();
        float speed = (float) Math.max(0.0D, Math.min(1.0D, speedMultiplier));
        stack.set(DataComponents.USE_EFFECTS, new UseEffects(canSprint, vibrations, speed));
        return true;
    }

    /** Back to the item type's own use effects, so a stamped stack stacks with fresh ones again. */
    @Override
    public void clearUseEffects(ItemRef item) {
        if (item == null || item.isEmpty()) {
            return;
        }
        ItemStack stack = ModRefs.item(item);
        UseEffects prototype = stack.getPrototype().get(DataComponents.USE_EFFECTS);
        if (prototype == null) {
            stack.remove(DataComponents.USE_EFFECTS);
        } else {
            stack.set(DataComponents.USE_EFFECTS, prototype);
        }
    }

    private static void send(PlayerRef player, FxFrame frame) {
        if (player.isOnline() && FidelityChannels.has(player.uuid(), FidelityProtocol.WORLD_UI)) {
            FidelityChannels.send(player.uuid(), frame, FxPriority.GAMEPLAY);
        }
    }
}
