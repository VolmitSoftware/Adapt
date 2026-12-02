package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.xp.CombatXp;
import art.arcane.adapt.api.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;

/** The victim filter and damage cap of Unarmed's own combat XP, for adaptations that pay XP per hit or per target. */
final class UnarmedXp {
  private UnarmedXp() {
  }

  /** A living victim other than the player, not an armor stand, that skill combat XP pays for. */
  static boolean pays(Adaptation<?> source, PlayerRef player, EntityRef victim) {
    return victim instanceof LivingRef && !victim.has(EntityTrait.ARMOR_STAND) && !victim.uuid().equals(player.uuid())
        && MobOrigin.paysKillReward(source.getSkill(), player, victim);
  }

  /** {@code damage} capped by the victim's remaining health; 0 for a victim {@link #pays} rejects. */
  static double credited(Adaptation<?> source, PlayerRef player, EntityRef victim, double damage) {
    return pays(source, player, victim) && victim instanceof LivingRef living
        ? CombatXp.effectiveDamage(damage, living.health()) : 0D;
  }
}
