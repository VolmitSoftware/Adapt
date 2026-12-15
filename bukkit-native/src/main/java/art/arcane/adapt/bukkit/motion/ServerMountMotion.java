package art.arcane.adapt.bukkit.motion;

import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;

/** The rider simulates a saddled mount and reports the resulting positions back to Paper. */
public final class ServerMountMotion {
  private ServerMountMotion() {
  }

  public static boolean send(Player player, int mountId, double x, double y, double z) {
    if (!(player instanceof CraftPlayer craft)) {
      return false;
    }
    ServerPlayer rider = craft.getHandle();
    Entity mount = rider.getVehicle();
    if (mount == null || mount.getId() != mountId || mount.getControllingPassenger() != rider) {
      return false;
    }
    rider.connection.send(new ClientboundSetEntityMotionPacket(mountId, new Vec3(x, y, z)));
    return true;
  }
}
