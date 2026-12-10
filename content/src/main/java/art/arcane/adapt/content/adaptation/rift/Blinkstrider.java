package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;

/**
 * The Mastery of Rift Blink, Pearl Rebound, Anti-Levitation and Rift Resistance: sneaking while a thrown pearl flies
 * lands you where it is, and every rift teleport gives a short Resistance.
 */
public final class Blinkstrider {
  public static final Id ID = Id.adapt("rift/blinkstrider");
  public static final List<Id> MEMBERS = List.of(RiftBlink.ID, RiftPearlRebound.ID, RiftDescent.ID, RiftResist.ID);

  private Blinkstrider() {
  }

  /** Keeps track of a plain pearl {@code p} just threw, so a sneak can arrive at it. */
  static void thrown(RiftPearlRebound rebound, PlayerRef p, ProjectileRef pearl) {
    if (rebound.mastery(p, ID)) {
      RiftPearlBounce.flying(p.uuid(), pearl);
    }
  }

  /** Lands {@code p} where their pearl in the air is now, ending its flight. */
  static void arrive(RiftPearlRebound rebound, PlayerRef p) {
    if (!rebound.mastery(p, ID)) {
      return;
    }
    EntityRef pearl = RiftPearlBounce.takeFlying(p.uuid());
    if (pearl == null || !pearl.location().sameWorld(p.location())) {
      return;
    }
    Loc arrival = pearl.location().withRotation(p.location().yaw(), p.location().pitch());
    pearl.remove();
    RiftPearlBounce.arrive(p, arrival);
  }
}
