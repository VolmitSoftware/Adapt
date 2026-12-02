package art.arcane.adapt.mod.fidelity.viewer;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.viewer.ClientStatePort;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.mod.fidelity.state.ClientStates;
import art.arcane.adapt.mod.fidelity.state.PlayerStates;
import art.arcane.adapt.mod.fidelity.state.PlayerWindows;
import art.arcane.adapt.mod.platform.ModHosts;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Client state frames, with the server half of each state kept in {@link PlayerWindows#SERVER}. */
public final class ModClientStatePort implements ClientStatePort {
    private final Set<UUID> frozen = ConcurrentHashMap.newKeySet();

    public ModClientStatePort() {
        ModHosts.onServerTick(this::tick);
    }

    @Override
    public boolean renders(PlayerRef viewer) {
        return viewer != null && viewer.isOnline() && FidelityChannels.has(viewer.uuid(), FidelityProtocol.WORLD_UI);
    }

    @Override
    public boolean guardWindow(PlayerRef player, int ticks) {
        return ticks > 0 && send(player, ClientStates.GUARD_WINDOW,
            FxArgs.builder().number(ClientStates.TICKS, ticks).build());
    }

    @Override
    public boolean attackCharge(PlayerRef player, float charge) {
        if (!renders(player) || !Float.isFinite(charge)) {
            return false;
        }
        PlayerStates.attackCharge(ModRefs.player(player), charge);
        return send(player, ClientStates.ATTACK_CHARGE, FxArgs.builder().number(ClientStates.CHARGE, charge).build());
    }

    @Override
    public boolean freezeEffectTimers(PlayerRef player, int ticks) {
        if (!renders(player)) {
            return false;
        }
        open(player, ClientStates.FREEZE_EFFECTS, 1.0D, ticks);
        if (ticks > 0) {
            frozen.add(player.uuid());
        }
        return send(player, ClientStates.FREEZE_EFFECTS, FxArgs.builder().number(ClientStates.TICKS, ticks).build());
    }

    @Override
    public boolean keepSprint(PlayerRef player, int ticks) {
        return send(player, ClientStates.KEEP_SPRINT, FxArgs.builder().number(ClientStates.TICKS, ticks).build());
    }

    @Override
    public boolean swingSpeed(PlayerRef player, double factor, int ticks) {
        if (!renders(player) || !Double.isFinite(factor) || factor <= 0.0D) {
            return false;
        }
        open(player, ClientStates.SWING_SPEED, factor, ticks);
        return send(player, ClientStates.SWING_SPEED, FxArgs.builder().number(ClientStates.FACTOR, factor)
            .number(ClientStates.TICKS, ticks).build());
    }

    @Override
    public boolean offhandAttacks(PlayerRef player, int ticks) {
        if (!renders(player)) {
            return false;
        }
        open(player, ClientStates.OFFHAND_ATTACKS, 1.0D, ticks);
        return send(player, ClientStates.OFFHAND_ATTACKS, FxArgs.builder().number(ClientStates.TICKS, ticks).build());
    }

    @Override
    public boolean suppressHurtTilt(PlayerRef player, int ticks) {
        return send(player, ClientStates.HURT_TILT, FxArgs.builder().number(ClientStates.TICKS, ticks).build());
    }

    @Override
    public boolean soundPitch(PlayerRef player, double factor, int ticks) {
        if (!Double.isFinite(factor) || factor <= 0.0D) {
            return false;
        }
        return send(player, ClientStates.SOUND_PITCH, FxArgs.builder().number(ClientStates.FACTOR, factor)
            .number(ClientStates.TICKS, ticks).build());
    }

    private boolean send(PlayerRef player, Id kind, FxArgs args) {
        if (!renders(player)) {
            return false;
        }
        FidelityChannels.send(player.uuid(), new FxFrame.ClientState(kind, args), FxPriority.GAMEPLAY);
        return true;
    }

    private static void open(PlayerRef player, Id kind, double factor, int ticks) {
        ServerPlayer handle = ModRefs.player(player);
        PlayerWindows.SERVER.open(player.uuid(), kind, factor, null, handle.tickCount, ticks);
    }

    private void tick(MinecraftServer server) {
        if (frozen.isEmpty()) {
            return;
        }
        for (UUID uuid : frozen) {
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);
            if (player == null || !PlayerWindows.SERVER.active(uuid, ClientStates.FREEZE_EFFECTS, player.tickCount)) {
                frozen.remove(uuid);
                continue;
            }
            PlayerStates.holdEffects(player);
        }
    }
}
