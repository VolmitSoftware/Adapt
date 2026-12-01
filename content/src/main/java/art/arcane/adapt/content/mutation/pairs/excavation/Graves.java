package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Graves the Excavation abilities open. Inside a mutation Grave Digger is fused into Gravekeeper, which no longer
 * disturbs graves, so each grave ability rolls its own grave on earthen shovel digs. A grave mob carries the digger's
 * id.
 */
public final class Graves {
  private static final DataKey<String> DIGGER = DataKey.adapt("excavation_pair_grave", DataCodecs.STRING);

  private Graves() {
  }

  /** A player's own shovel dig of earthen grave soil that rolls under {@code chance}. */
  public static boolean rolls(BlockBreakEvent e, double chance) {
    return Digging.shovelDig(e) && ExcavationFinds.isGraveSoil(e.block().type())
        && ThreadLocalRandom.current().nextDouble() < chance;
  }

  /** Raises a zombie or skeleton from the dug block, marked as dug by {@code digger}; null when nothing spawned. */
  static @Nullable EntityRef raise(PlayerRef digger, Loc at, boolean hunts) {
    Id type = ThreadLocalRandom.current().nextBoolean() ? Id.minecraft("zombie") : Id.minecraft("skeleton");
    return at.world().spawn(type, at.add(0.5D, 0D, 0.5D), (EntityRef entity) -> {
      mark(entity, digger);
      if (hunts && entity instanceof MobRef mob) {
        mob.setTarget(digger);
      }
    });
  }

  static void mark(EntityRef entity, PlayerRef digger) {
    entity.data().set(DIGGER, digger.uuid().toString());
  }

  /** The player who dug {@code entity} up, or null when it is not a grave mob. */
  static @Nullable UUID digger(@Nullable EntityRef entity) {
    if (entity == null || !entity.data().has(DIGGER)) {
      return null;
    }
    try {
      return UUID.fromString(entity.data().get(DIGGER));
    } catch (IllegalArgumentException invalid) {
      return null;
    }
  }
}
