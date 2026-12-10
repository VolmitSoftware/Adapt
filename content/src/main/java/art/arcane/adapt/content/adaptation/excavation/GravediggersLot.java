package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Treasure Hunter, Grave Digger and Mudlark: dug-up treasure goes to the inventory, and disturbing a
 * grave gives Resistance.
 */
public final class GravediggersLot {
  public static final Id ID = Id.adapt("excavation/gravediggers_lot");
  public static final List<Id> MEMBERS = List.of(ExcavationTreasureHunter.ID, ExcavationGraveDigger.ID, ExcavationMudlark.ID);

  private GravediggersLot() {
  }

  /** After {@code digger} disturbs a grave: with the Mastery, Resistance against what rises. */
  static void shield(ExcavationGraveDigger graveDigger, PlayerRef digger) {
    if (graveDigger.mastery(digger, ID) && graveDigger.getSkill() instanceof SkillExcavation skill) {
      digger.addEffect(skill.gravediggersLotResistance());
    }
  }
}
