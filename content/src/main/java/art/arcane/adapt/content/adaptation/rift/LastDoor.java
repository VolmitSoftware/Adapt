package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** The Mastery of Void Skin and Rift Visage: a Void Skin escape also turns you invisible. */
public final class LastDoor {
  public static final Id ID = Id.adapt("rift/last_door");
  public static final List<Id> MEMBERS = List.of(RiftVoidSkin.ID, RiftVisage.ID);
  private static final Id INVISIBILITY = Id.minecraft("invisibility");

  private LastDoor() {
  }

  /** Turns {@code p} invisible after the Void Skin escape that just saved them. */
  static void vanish(RiftVoidSkin skin, PlayerRef p) {
    if (skin.mastery(p, ID)) {
      p.addEffect(EffectInstance.of(INVISIBILITY, skin.lastDoorInvisibleTicks(), 0));
    }
  }
}
