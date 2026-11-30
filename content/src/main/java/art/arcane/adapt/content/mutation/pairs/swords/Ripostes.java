package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/** The riposte moments the Swords riposte abilities share. */
final class Ripostes {
  private Ripostes() {
  }

  /**
   * The sword hit of {@code e} that spends the attacker's armed Riposte Window, as {@code ability} may act on it, or
   * null. Read at HIGH priority, before Riposte Window spends it.
   */
  static Adaptation.@Nullable MeleeContext riposteHit(Adaptation<?> ability, EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef attacker) || ability.getActiveLevel(attacker) <= 0
        || !SwordsKit.riposteArmed(attacker)) {
      return null;
    }
    return ability.resolveMeleeContext(e, ItemKinds::isSword);
  }

  /** The player's Riposte Window level; 0 without it. */
  static int riposteLevel(PlayerRef player) {
    return SwordsKit.level(player, SwordsKit.riposteWindow());
  }

  /** The living creature behind a hit: the attacker of a melee hit or the shooter of a projectile. */
  static @Nullable LivingRef attacker(EntityDamageByEntityEvent e) {
    EntityRef damager = e.damager();
    if (damager instanceof ProjectileRef projectile) {
      return projectile.shooter() instanceof LivingRef shooter ? shooter : null;
    }
    return damager instanceof LivingRef living ? living : null;
  }

  /** Whether the player is raising a shield in either hand. */
  static boolean shieldUp(PlayerRef player) {
    return SwordsRiposteWindow.shieldBlocking(player);
  }

  /** The horizontal direction from {@code from} to {@code to}, or the player's facing when they overlap. */
  static Vec3 away(Vec3 from, Vec3 to, Vec3 fallback) {
    Vec3 push = to.subtract(from).withY(0D);
    if (push.lengthSquared() < 1.0E-6D) {
      push = fallback.withY(0D);
    }
    return push.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : push.normalize();
  }
}
