package art.arcane.adapt.engine.xp;

import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.util.common.scheduling.Tasks;

public final class CombatXp {
  private static final DataKey<Byte> GRAVE_MOB_KEY = DataKey.adapt("excavation_grave_mob", DataCodecs.BYTE);

  private CombatXp() {
  }

  public static double credit(CombatXpLedger ledger, String skill, PlayerRef player, EntityDamageByEntityEvent event) {
    if (event.isCancelled() || !(event.entity() instanceof LivingRef victim)
        || !Tasks.isOwnedByCurrentRegion(victim) || victim.isDead() || victim.isInvulnerable()
        || victim.uuid().equals(player.uuid())
        || !MobOrigin.paysKillReward(XpTuning.of(skill), player, victim)) {
      return 0D;
    }
    return ledger.claim(skill, victim.uuid(), effectiveDamage(event.finalDamage(), victim.health()),
        victim.maxHealth(), System.currentTimeMillis());
  }

  public static double effectiveDamage(double finalDamage, double remainingHealth) {
    if (!Double.isFinite(finalDamage) || !Double.isFinite(remainingHealth)) {
      return 0D;
    }
    return Math.max(0D, Math.min(finalDamage, remainingHealth));
  }

  public static double creditDefense(CombatXpLedger ledger, String skill, PlayerRef player,
                                    EntityDamageByEntityEvent event, double damage) {
    LivingRef attacker = attacker(event.damager());
    if (event.isCancelled() || attacker == null || attacker.uuid().equals(player.uuid())
        || !MobOrigin.paysKillReward(XpTuning.of(skill), player, attacker)) {
      return 0D;
    }
    return ledger.claim(skill, attacker.uuid(), damage, player.maxHealth(), System.currentTimeMillis());
  }

  /**
   * The living entity a defense budget is charged to: a projectile's shooter, primed TNT's igniter, or the damager itself.
   * Null for damage nobody living answers for, such as dispensed arrows, duped TNT or end crystals.
   */
  private static LivingRef attacker(EntityRef damager) {
    if (damager == null || damager instanceof LivingRef) {
      return (LivingRef) damager;
    }
    EntityRef source = damager instanceof ProjectileRef projectile ? projectile.shooter() : damager.responsibleEntity();
    return source instanceof LivingRef living ? living : null;
  }

  public static boolean isGraveMob(EntityRef entity) {
    return entity.data().has(GRAVE_MOB_KEY);
  }
}
