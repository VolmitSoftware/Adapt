package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.world.FoodPort;
import art.arcane.adapt.api.world.FoodSpec;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.mod.platform.ModHosts;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-player food. Grants live in {@link FoodGrants}; each one reaches the owner's client as a food client state
 * frame before they can eat, so the client starts the eating animation itself. A player who reconnects gets every
 * grant again.
 */
public final class ModFoodPort implements FoodPort {
    public static final Id KIND = Id.adapt("client/food");
    public static final String ITEM = "item";
    public static final String GRANTED = "granted";
    public static final String TICKS = "ticks";
    public static final String ALWAYS = "always";

    private final Set<UUID> delivered = ConcurrentHashMap.newKeySet();

    public ModFoodPort() {
        ModHosts.onServerTick(this::tick);
        ModHosts.onServerStopping((MinecraftServer server) -> {
            FoodGrants.clearServer();
            delivered.clear();
        });
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean grant(PlayerRef player, Id item, FoodSpec spec) {
        if (player == null || item == null || spec == null) {
            return false;
        }
        FoodGrants.grant(player.uuid(), item, spec);
        if (delivered.contains(player.uuid())) {
            send(player.uuid(), item, spec);
        }
        return true;
    }

    @Override
    public void revoke(PlayerRef player, Id item) {
        if (player == null || item == null) {
            return;
        }
        FoodGrants.revoke(player.uuid(), item);
        if (delivered.contains(player.uuid())) {
            send(player.uuid(), item, null);
        }
    }

    @Override
    public Optional<FoodSpec> of(PlayerRef player, Id item) {
        if (player == null || item == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(FoodGrants.granted(player.uuid()).get(item));
    }

    /** The client state frame for one grant; a null spec revokes it. */
    public static FxFrame.ClientState frame(Id item, FoodSpec spec) {
        FxArgs.Builder args = FxArgs.builder().id(ITEM, Objects.requireNonNull(item, "item"))
            .flag(GRANTED, spec != null);
        if (spec != null) {
            args.integer(TICKS, Math.max(1, spec.eatTicks())).flag(ALWAYS, spec.alwaysEdible());
        }
        return new FxFrame.ClientState(KIND, args.build());
    }

    private void tick(MinecraftServer server) {
        if (!delivered.isEmpty()) {
            delivered.removeIf((UUID id) -> server.getPlayerList().getPlayer(id) == null);
        }
        for (UUID id : new ArrayList<>(FoodGrants.holders())) {
            if (delivered.contains(id)) {
                continue;
            }
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null || !FidelityChannels.has(id, FidelityProtocol.WORLD_UI)) {
                continue;
            }
            delivered.add(id);
            for (Map.Entry<Id, FoodSpec> entry : FoodGrants.granted(id).entrySet()) {
                send(id, entry.getKey(), entry.getValue());
            }
        }
    }

    private static void send(UUID player, Id item, FoodSpec spec) {
        if (FidelityChannels.has(player, FidelityProtocol.WORLD_UI)) {
            FidelityChannels.send(player, frame(item, spec), FxPriority.GAMEPLAY);
        }
    }
}
