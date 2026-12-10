package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** The Mastery of Earth Mover, Burrow, Clod Hurler and Soft Fall: the wave throws a dirt clod at every mob it hits. */
public final class Earthshaper {
  public static final Id ID = Id.adapt("excavation/earthshaper");
  public static final List<Id> MEMBERS = List.of(ExcavationEarthMover.ID, ExcavationBurrow.ID, ExcavationClodHurler.ID,
      ExcavationSoftFall.ID);

  private Earthshaper() {
  }

  /** After the wave hits {@code target}: with the Mastery, the player's Clod Hurler throws a dirt clod at it. */
  static void clod(ExcavationEarthMover wave, PlayerRef player, LivingRef target) {
    AdaptApi.scheduler().runEntity(player, () -> {
      if (wave.mastery(player, ID)
          && AdaptApi.content().adaptation(ExcavationClodHurler.ID).orElse(null) instanceof ExcavationClodHurler hurler) {
        hurler.hurlConjuredDirt(player, target);
      }
    });
  }
}
