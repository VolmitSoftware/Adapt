package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** The Mastery of Bark Hide and Axe Ground Smash: a smash spends the bark hearts to grow its radius and damage. */
public final class Ironbark {
  public static final Id ID = Id.adapt("axes/ironbark");
  public static final List<Id> MEMBERS = List.of(AxeBarkHide.ID, AxeGroundSmash.ID);

  private Ironbark() {
  }

  /**
   * What a smash of {@code player} multiplies its radius and damage by: with the Mastery it spends the Bark Hide hearts
   * and grows by the configured share for each, otherwise 1.
   */
  static double boost(AxeGroundSmash smash, PlayerRef player) {
    if (!smash.mastery(player, ID) || !(AdaptApi.content().adaptation(AxeBarkHide.ID).orElse(null) instanceof AxeBarkHide bark)) {
      return 1D;
    }
    return 1D + bark.spendHearts(player) * Math.max(0D, smash.getConfig().masteryIronbarkBoostPerHeart);
  }
}
