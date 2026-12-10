package art.arcane.adapt.gameplay.proof;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;

import java.util.concurrent.CompletableFuture;

/** Paper's teleportAsync where the server has it; Spigot lacks it, so there the entity teleports in place. */
public final class ProofTeleport {
    private static final boolean ASYNC = hasAsync();

    private ProofTeleport() {
    }

    public static CompletableFuture<Boolean> to(Entity entity, Location target) {
        return to(entity, target, TeleportCause.PLUGIN);
    }

    public static CompletableFuture<Boolean> to(Entity entity, Location target, TeleportCause cause) {
        if (ASYNC) {
            return entity.teleportAsync(target, cause);
        }
        return CompletableFuture.completedFuture(entity.teleport(target, cause));
    }

    private static boolean hasAsync() {
        try {
            Entity.class.getMethod("teleportAsync", Location.class, TeleportCause.class);
            return true;
        } catch (NoSuchMethodException absent) {
            return false;
        }
    }
}
