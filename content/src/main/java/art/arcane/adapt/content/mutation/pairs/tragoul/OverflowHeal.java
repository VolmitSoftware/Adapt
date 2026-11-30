package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.content.adaptation.tragoul.TragoulDrain;
import art.arcane.adapt.content.adaptation.tragoul.TragoulHealing;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSiphon;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSoulSiphon;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import org.jetbrains.annotations.Nullable;

/**
 * What Will of Pain and Soul Siphon do on a hit, read from the originals or from Crimson Tide, which drains and
 * siphons in their place once learned. The heal past full health is estimated from the hit itself, so it can be
 * spent in the same handler.
 */
final class OverflowHeal {
  private OverflowHeal() {
  }

  /** Health Will of Pain drains from each attacker of the player; 0 without it or Crimson Tide. */
  static double drain(PlayerRef player) {
    double drain = 0D;
    TragoulHealing will = PairAbility.owned(TragoulHealing.ID, TragoulHealing.class);
    int willLevel = MarrowSpends.level(TragoulHealing.ID, player);
    if (will != null && willLevel > 0) {
      drain = will.getDrainDamage(willLevel);
    }
    CrimsonTide tide = PairAbility.owned(CrimsonTide.ID, CrimsonTide.class);
    int tideLevel = MarrowSpends.level(CrimsonTide.ID, player);
    if (tide != null && tideLevel > 0) {
      drain = Math.max(drain, tide.getDrainDamage(tideLevel));
    }
    return drain;
  }

  /** Share of credited damage Soul Siphon returns to the player; 0 without it or Crimson Tide. */
  static double siphonShare(PlayerRef player) {
    double share = 0D;
    TragoulSoulSiphon siphon = PairAbility.owned(TragoulSoulSiphon.ID, TragoulSoulSiphon.class);
    int siphonLevel = MarrowSpends.level(TragoulSoulSiphon.ID, player);
    if (siphon != null && siphonLevel > 0) {
      share = siphon.getHealPercent(siphonLevel);
    }
    CrimsonTide tide = PairAbility.owned(CrimsonTide.ID, CrimsonTide.class);
    int tideLevel = MarrowSpends.level(CrimsonTide.ID, player);
    if (tide != null && tideLevel > 0) {
      share = Math.max(share, tide.getHealPercent(tideLevel));
    }
    return share;
  }

  /** Most health Soul Siphon heals the player in a second. */
  static double siphonCap(PlayerRef player) {
    double cap = 0D;
    TragoulSoulSiphon siphon = PairAbility.owned(TragoulSoulSiphon.ID, TragoulSoulSiphon.class);
    int siphonLevel = MarrowSpends.level(TragoulSoulSiphon.ID, player);
    if (siphon != null && siphonLevel > 0) {
      cap = siphon.getHealCapPerSecond(siphonLevel);
    }
    CrimsonTide tide = PairAbility.owned(CrimsonTide.ID, CrimsonTide.class);
    int tideLevel = MarrowSpends.level(CrimsonTide.ID, player);
    if (tide != null && tideLevel > 0) {
      cap = Math.max(cap, tide.getHealCapPerSecond(tideLevel));
    }
    return cap;
  }

  /** The living attacker behind a hit on {@code victim}, never the victim itself. */
  static @Nullable LivingRef attacker(EntityDamageEvent e, LivingRef victim) {
    LivingRef attacker = TragoulDrain.resolveAttacker(e);
    return attacker == null || attacker.uuid().equals(victim.uuid()) ? null : attacker;
  }

  /** The player a hit is credited to, as Soul Siphon reads it. */
  static @Nullable PlayerRef dealer(EntityDamageEvent e) {
    PlayerRef dealer = TragoulSiphon.resolveDamageOwner(e);
    return dealer == null || dealer.uuid().equals(e.entity().uuid()) ? null : dealer;
  }

  /** Health the drain on this hit would restore past the player's full health. */
  static double drainOverflow(PlayerRef player, EntityDamageEvent e, LivingRef attacker) {
    double drained = Math.min(drain(player), Math.max(0D, attacker.health()));
    double after = player.health() - Math.max(0D, e.finalDamage() - player.absorption());
    return Math.max(0D, after + drained - player.maxHealth());
  }

  /** Healing Soul Siphon would give the dealer for this hit, before full health caps it. */
  static double siphonHeal(PlayerRef dealer, EntityDamageEvent e, LivingRef victim) {
    double accepted = Math.max(0D, Math.min(e.finalDamage(), victim.health() + victim.absorption()));
    return Math.min(accepted * siphonShare(dealer), siphonCap(dealer));
  }

  /** Healing Soul Siphon would give the dealer for this hit past their full health. */
  static double siphonOverflow(PlayerRef dealer, EntityDamageEvent e, LivingRef victim) {
    double missing = Math.max(0D, dealer.maxHealth() - dealer.health());
    return Math.max(0D, siphonHeal(dealer, e, victim) - missing);
  }
}
