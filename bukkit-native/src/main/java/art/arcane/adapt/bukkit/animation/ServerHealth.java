package art.arcane.adapt.bukkit.animation;

import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.LivingEntity;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;

import java.util.List;

/** Synchronizes the owner's display health before vanilla's next food and health packet. */
public final class ServerHealth {
  private ServerHealth() {
  }

  public static void sync(Player player) {
    if (player instanceof CraftPlayer craft && player.isOnline()) {
      var handle = craft.getHandle();
      handle.connection.send(new ClientboundSetEntityDataPacket(handle.getId(), List.of(
          SynchedEntityData.DataValue.create(LivingEntity.DATA_HEALTH_ID, craft.getScaledHealth()))));
    }
  }
}
