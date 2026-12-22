package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.tragoul.TragoulReactiveDamage;
import art.arcane.adapt.content.adaptation.tragoul.TragoulReflection;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * Thorns and Will of Pain as a TragOul pair holder has them. Mutating TragOul hands both to Crimson Tide, so their
 * numbers are Crimson Tide's at its level.
 */
final class ThornsHits {
  private ThornsHits() {
  }

  static @Nullable CrimsonTide tide() {
    CrimsonTide tide = PairAbility.owned(CrimsonTide.ID, CrimsonTide.class);
    return tide == null || !tide.isEnabled() ? null : tide;
  }

  static int tideLevel(PlayerRef player) {
    CrimsonTide tide = tide();
    return tide == null ? 0 : tide.getActiveLevel(player);
  }

  /** The Thorns damage Crimson Tide reflects for the player, 0 without it. */
  static double thorns(PlayerRef player) {
    CrimsonTide tide = tide();
    int level = tide == null ? 0 : tide.getActiveLevel(player);
    return level <= 0 ? 0D : tide.getReflectDamage(level);
  }

  /** The health Crimson Tide's Will of Pain drains from an attacker, 0 without it. */
  static double drain(PlayerRef player) {
    CrimsonTide tide = tide();
    int level = tide == null ? 0 : tide.getActiveLevel(player);
    return level <= 0 ? 0D : tide.getDrainDamage(level);
  }

  /** The level an original works at for the player, with what an upgrade lends it. */
  static int level(PlayerRef player, Id original) {
    return Mutations.workingLevel(AdaptApi.content().adaptation(original).orElse(null), player);
  }

  /** The living attacker behind a hit on a player, or null for anything else, a reflected hit included. */
  static @Nullable LivingRef attacker(EntityDamageByEntityEvent e) {
    if (TragoulReactiveDamage.isActive() || AbilityDamage.dealing() || !(e.entity() instanceof PlayerRef player)) {
      return null;
    }
    LivingRef attacker = TragoulReflection.attacker(e.damager());
    return attacker == null || attacker.uuid().equals(player.uuid()) ? null : attacker;
  }

  /** Drains up to {@code damage} health from {@code target} into the player, never past the player's most health. */
  static void drain(Adaptation<?> owner, PlayerRef player, LivingRef target, double damage) {
    if (!(damage > 0D)) {
      return;
    }
    AdaptApi.scheduler().runEntity(target, () -> {
      if (!target.isValid() || target.isDead() || !AdaptationDamageTargets.allows(target, false)
          || !owner.canDamageTarget(player, target)) {
        return;
      }
      double before = target.health();
      AbilityDamage.deal(target, damage, player);
      double drained = Math.max(0D, before - (target.isDead() ? 0D : target.health()));
      if (drained > 0D) {
        AdaptApi.scheduler().runEntity(player, () -> heal(player, drained, true));
      }
    });
  }

  /**
   * Heals the player by up to {@code amount}. With {@code pastCap} the health is set directly; without it the heal goes
   * through Crimson Tide's per-second siphon cap when the player holds it.
   */
  static void heal(PlayerRef player, double amount, boolean pastCap) {
    if (!player.isOnline() || player.isDead()) {
      return;
    }
    CrimsonTide tide = pastCap ? null : tide();
    if (tide != null && tide.getActiveLevel(player) > 0) {
      tide.heal(player, amount);
      return;
    }
    double most = player.attributeValue(Attributes.MAX_HEALTH);
    double max = Double.isNaN(most) ? 20D : most;
    player.setHealth(Math.min(max, player.health() + amount));
  }

  /**
   * Deals {@code damage} to {@code target} in the player's name on the target's thread, when it may be hurt. The
   * target's hurt cooldown is cleared first: the Thorns reflection it answers has just started it, and a smaller hit
   * inside it would be lost.
   */
  static void strike(Adaptation<?> owner, PlayerRef player, LivingRef target, double damage) {
    if (!(damage > 0D)) {
      return;
    }
    AdaptApi.scheduler().runEntity(target, () -> {
      if (target.isValid() && !target.isDead() && AdaptationDamageTargets.allows(target, false)
          && owner.canDamageTarget(player, target)) {
        AbilityDamage.deal(target, damage, player);
      }
    });
  }
}
