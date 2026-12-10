package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Fire Resistance, Ashwalker, Ghast Ward and Lava Walker: a fireball Ghast Ward takes leaves the player
 * unlit and throws them less far.
 */
public final class Fireproof {
  public static final Id ID = Id.adapt("nether/fireproof");
  public static final List<Id> MEMBERS = List.of(NetherFireResist.ID, NetherAshwalker.ID, NetherGhastWard.ID,
      NetherLavaWalker.ID);

  private Fireproof() {
  }

  /** The fire ticks a warded fireball may leave on {@code p}: none with the Mastery, else {@code maxFireTicks}. */
  static int fireTicks(NetherGhastWard ward, PlayerRef p, int maxFireTicks) {
    return ward.mastery(p, ID) ? 0 : maxFireTicks;
  }
}
