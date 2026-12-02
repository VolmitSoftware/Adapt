package art.arcane.adapt.content.adaptation;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockHit;
import art.arcane.adapt.platform.world.RayHit;
import org.jetbrains.annotations.Nullable;

/** What a player looks at when a binding press stands in for a click on it. */
public final class Aim {
  /** Survival reach for a click on an entity or a block. */
  public static final double REACH = 4.5D;

  private Aim() {
  }

  /** The entity the player looks at within {@link #REACH}, not behind a block; null for none. */
  public static @Nullable EntityRef entity(PlayerRef player) {
    Loc eye = player.eyeLocation();
    RayHit hit = player.world().rayTrace(eye.position(), eye.direction(), REACH, false, 0.1D,
        (EntityRef entity) -> !entity.uuid().equals(player.uuid()));
    return hit == null ? null : hit.entity();
  }

  /** The block and face the player looks at within {@link #REACH}; null for none. */
  public static @Nullable BlockHit block(PlayerRef player) {
    Loc eye = player.eyeLocation();
    return player.world().rayTraceBlockHit(eye.position(), eye.direction(), REACH, false);
  }
}
