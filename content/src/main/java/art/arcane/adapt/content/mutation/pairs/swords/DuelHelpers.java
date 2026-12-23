package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.adaptation.sword.SwordDuels;
import art.arcane.adapt.content.adaptation.sword.SwordsDuelistsFocus;
import art.arcane.adapt.content.adaptation.sword.upgraded.DuelistsVerdict;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/** Duel reads for the Swords abilities built on Duelist's Focus: who is engaged, who the duel is with, and armor. */
final class DuelHelpers {
  private static final int MOST_ENGAGED = 8;
  private static final long TICK_MILLIS = 50L;

  private DuelHelpers() {
  }

  /** Server time in milliseconds counted from the server tick, so it moves with ticks. */
  static long now() {
    return AdaptApi.clock().tick() * TICK_MILLIS;
  }

  /** Monsters and other players within Duelist's Verdict's duel radius, counted as it counts them, at most 8. */
  static List<LivingRef> engaged(PlayerRef player) {
    List<LivingRef> foes = new ArrayList<>();
    double radius = SwordsKit.DUEL_RADIUS;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (entity.uuid().equals(player.uuid()) || !(entity instanceof LivingRef living) || living.isDead()) {
        continue;
      }
      if (entity.has(EntityTrait.MONSTER) || SwordDuels.participatingPlayer(entity)) {
        foes.add(living);
        if (foes.size() >= MOST_ENGAGED) {
          break;
        }
      }
    }
    return foes;
  }

  /** The one foe of the player's duel, or null when Duelist's Focus does not hold. */
  static @Nullable LivingRef duelFoe(PlayerRef player) {
    if (SwordsKit.level(player, SwordsDuelistsFocus.ID) <= 0) {
      return null;
    }
    List<LivingRef> foes = engaged(player);
    return foes.size() == 1 ? foes.get(0) : null;
  }

  /**
   * Whether the player's duel holds once foes that {@code ignored} accepts are left out, while Duelist's Verdict's own
   * count does not hold: the widened duel an ability grants on top of it.
   */
  static boolean widenedDuel(PlayerRef player, Predicate<LivingRef> ignored) {
    if (SwordsKit.level(player, SwordsDuelistsFocus.ID) <= 0 || SwordsKit.verdict() == null) {
      return false;
    }
    List<LivingRef> foes = engaged(player);
    if (foes.size() <= 1) {
      return false;
    }
    int counted = 0;
    for (LivingRef foe : foes) {
      if (!ignored.test(foe)) {
        counted++;
      }
    }
    return counted == 1;
  }

  /**
   * Gives a hit the duel share Duelist's Verdict gives in a duel at the player's Verdict level: the attack
   * and finishing bonus when the player strikes, the reduction when they are struck. False when nothing changed.
   */
  static boolean grantDuel(EntityDamageByEntityEvent e, PlayerRef player, boolean defence) {
    DuelistsVerdict verdict = SwordsKit.verdict();
    int level = verdict == null ? 0 : verdict.getActiveLevel(player);
    if (verdict == null || level <= 0 || e.damage() <= 0D) {
      return false;
    }
    if (defence) {
      e.setDamage(Math.max(0D, e.damage() * (1D - verdict.getDamageReduction(level))));
      return true;
    }
    double multiplier = 1D + verdict.getBonusDamage(level);
    if (e.entity() instanceof LivingRef target && verdict.finishing(target)) {
      multiplier += verdict.getFinishingBonus(level);
    }
    e.setDamage(e.damage() * multiplier);
    return true;
  }

  /** The living attacker of a hit: the damager, or the shooter of a projectile. */
  static @Nullable LivingRef attacker(EntityDamageByEntityEvent e) {
    EntityRef damager = e.damager();
    if (damager instanceof ProjectileRef projectile && projectile.shooter() instanceof LivingRef shooter) {
      return shooter;
    }
    return damager instanceof LivingRef living ? living : null;
  }

  /** The living creature {@code foe} is fighting, when it is a mob with a target. */
  static @Nullable LivingRef targetOf(LivingRef foe) {
    return foe instanceof MobRef mob ? mob.target() : null;
  }

  /** Whether {@code golem} is bound to the player, or a golem they own. */
  static boolean ownsGolem(PlayerRef player, LivingRef golem) {
    Optional<GolemHandle> bound = GolemancyRuntime.handle(golem);
    if (bound.isPresent()) {
      return player.uuid().equals(bound.get().owner()) && !bound.get().isDormant();
    }
    return golem.has(EntityTrait.GOLEM) && player.uuid().equals(golem.tameOwner());
  }

  /**
   * How much more a hit of {@code damage} lands when {@code pierce} of the target's armor is ignored, by the vanilla
   * armor formula; 1 when the target has no armor.
   */
  static double pierceMultiplier(LivingRef target, double damage, double pierce) {
    double armor = target.hasAttribute(Attributes.ARMOR) ? target.attributeValue(Attributes.ARMOR) : 0D;
    if (armor <= 0D || damage <= 0D || pierce <= 0D) {
      return 1D;
    }
    double toughness = target.hasAttribute(Attributes.ARMOR_TOUGHNESS) ? target.attributeValue(Attributes.ARMOR_TOUGHNESS) : 0D;
    double full = taken(damage, armor, toughness);
    double pierced = taken(damage, armor * (1D - Math.min(1D, pierce)), toughness);
    return full <= 0D ? 1D : pierced / full;
  }

  private static double taken(double damage, double armor, double toughness) {
    double effective = Math.min(20D, Math.max(armor / 5D, armor - (damage / (2D + (toughness / 4D)))));
    return 1D - (effective / 25D);
  }
}
