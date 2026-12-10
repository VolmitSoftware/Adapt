package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.UUID;

/**
 * The Mastery of Hungry Shield, Herbalist's Hippo and Herbalist's Luck: Hippo food eaten past full is banked, and Hungry
 * Shield spends the bank before hunger.
 */
public final class ForagersTable {
  public static final Id ID = Id.adapt("herbalism/foragers_table");
  public static final List<Id> MEMBERS = List.of(HerbalismHungryShield.ID, HerbalismHungryHippo.ID, HerbalismLuck.ID);

  private ForagersTable() {
  }

  /** Banks {@code overflow} food Hippo could not fit under full, up to the configured bank. */
  static void bank(HerbalismHungryHippo hippo, PlayerRef player, int overflow) {
    if (overflow <= 0 || !hippo.mastery(player, ID)) {
      return;
    }
    double cap = ((SkillHerbalism.Config) hippo.getSkill().getConfig()).foragersTableBank;
    hippo.bank.compute(player.uuid(), (UUID id, Double held) -> Math.min(cap, (held == null ? 0D : held) + overflow));
  }

  /** Food in the player's bank that a member's Hungry Shield may spend. */
  static double banked(Adaptation<?> shield, PlayerRef player) {
    HerbalismHungryHippo hippo = hippo(shield, player);
    return hippo == null ? 0D : hippo.bank.getOrDefault(player.uuid(), 0D);
  }

  /** Takes {@code amount} food out of the player's bank. */
  static void spend(Adaptation<?> shield, PlayerRef player, double amount) {
    HerbalismHungryHippo hippo = hippo(shield, player);
    if (hippo != null && amount > 0D) {
      hippo.bank.computeIfPresent(player.uuid(), (UUID id, Double held) -> held - amount > 0D ? held - amount : null);
    }
  }

  private static HerbalismHungryHippo hippo(Adaptation<?> shield, PlayerRef player) {
    if (!MEMBERS.contains(shield.getId()) || !shield.mastery(player, ID)) {
      return null;
    }
    return AdaptApi.content().adaptation(HerbalismHungryHippo.ID).orElse(null) instanceof HerbalismHungryHippo hippo ? hippo : null;
  }
}
