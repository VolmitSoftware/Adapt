package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Blood Trail, Snare Line and Predator Focus: a mob a hunter's snare holds keeps the player's damage
 * ramp. The snared mob's Blood Trail is Snare Line's own masterwork.
 */
public final class Stalker {
  public static final Id ID = Id.adapt("hunter/stalker");
  public static final List<Id> MEMBERS = List.of(HunterBloodTrail.ID, HunterSnareLine.ID, HunterPredatorFocus.ID);
  private static final String ROOT = "root";
  private static final List<Id> SNARE_OWNERS = List.of(HunterSnareLine.ID, StalkersTrail.ID);

  private Stalker() {
  }

  /** Whether {@code player}'s ramp on {@code target} holds without running out, because a snare roots it. */
  static boolean holds(HunterPredatorFocus focus, PlayerRef player, EntityRef target) {
    if (!focus.mastery(player, ID) || !(target instanceof LivingRef mob)) {
      return false;
    }
    for (Id owner : SNARE_OWNERS) {
      if (mob.modifier(Attributes.MOVEMENT_SPEED, AdaptAttributeService.get().modifierKey(owner.toString(), ROOT)) != null) {
        return true;
      }
    }
    return false;
  }
}
