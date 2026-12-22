package art.arcane.adapt.bukkit.platform.entity;

import io.papermc.paper.entity.TeleportFlag;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.concurrent.CompletableFuture;

/** Teleports through Paper's teleport flags. Loaded only on Paper. */
final class PaperTeleports {
  private PaperTeleports() {
  }

  static CompletableFuture<Boolean> teleportRetainingPassengers(Entity entity, Location destination,
                                                                PlayerTeleportEvent.TeleportCause cause) {
    return entity.teleportAsync(destination, cause, TeleportFlag.EntityState.RETAIN_PASSENGERS);
  }

  /** Relative zero yaw and pitch, so a player's client keeps its own look instead of snapping to the server's. */
  static CompletableFuture<Boolean> teleportKeepingRotation(Entity entity, Location destination,
                                                            PlayerTeleportEvent.TeleportCause cause) {
    Location target = destination.clone();
    target.setYaw(0.0F);
    target.setPitch(0.0F);
    return entity.teleportAsync(target, cause, TeleportFlag.Relative.YAW, TeleportFlag.Relative.PITCH);
  }
}
