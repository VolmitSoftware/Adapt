package art.arcane.adapt.bukkit.animation;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;

import java.lang.reflect.Constructor;
import java.util.List;

/** Vanilla hand state for a player body that exists only on the receiving client. */
public final class ServerDecoyActions {
  private static final Constructor<?> SWING = swingConstructor();

  private ServerDecoyActions() {
  }

  public static void use(Player viewer, int entityId, boolean active, boolean offHand) {
    if (viewer instanceof CraftPlayer craft) {
      craft.getHandle().connection.send(new ClientboundSetEntityDataPacket(entityId, List.of(Flags.use(active, offHand))));
    }
  }

  public static void swing(Player viewer, int entityId, boolean offHand) {
    if (viewer instanceof CraftPlayer craft) {
      craft.getHandle().connection.send(swingPacket(entityId, offHand));
    }
  }

  // The dev bundle predates the separate swing packet. On newer servers the animation carries a duration and type.
  private static Constructor<?> swingConstructor() {
    try {
      return Class.forName("net.minecraft.network.protocol.game.ClientboundSwingAnimationPacket")
          .getConstructor(int.class, InteractionHand.class, SwingAnimation.class);
    } catch (ClassNotFoundException oldServer) {
      return null;
    } catch (NoSuchMethodException failure) {
      throw new LinkageError("Unsupported player swing packet", failure);
    }
  }

  static Packet<?> swingPacket(int entityId, boolean offHand) {
    if (SWING != null) {
      try {
        return (Packet<?>) SWING.newInstance(entityId, offHand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND,
            SwingAnimation.DEFAULT);
      } catch (ReflectiveOperationException failure) {
        throw new LinkageError("Could not create player swing packet", failure);
      }
    }
    FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
    try {
      buffer.writeVarInt(entityId);
      // The 26.1.2 and 26.2 animation packet uses action 0 for the main hand and 3 for the off hand.
      buffer.writeByte(offHand ? 3 : 0);
      return ClientboundAnimatePacket.STREAM_CODEC.decode(buffer);
    } finally {
      buffer.release();
    }
  }

  /** Read the protected vanilla metadata accessor and flag masks without assuming a protocol index. */
  private abstract static class Flags extends LivingEntity {
    private Flags(EntityType<? extends LivingEntity> type, Level level) {
      super(type, level);
    }

    static SynchedEntityData.DataValue<Byte> use(boolean active, boolean offHand) {
      int flags = active ? LIVING_ENTITY_FLAG_IS_USING | (offHand ? LIVING_ENTITY_FLAG_OFF_HAND : 0) : 0;
      return SynchedEntityData.DataValue.create(DATA_LIVING_ENTITY_FLAGS, (byte) flags);
    }
  }
}
