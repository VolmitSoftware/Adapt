package art.arcane.adapt.api.xp;

import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/** How a mob came to be, so kill rewards are not paid for farmed mobs. */
@ApiStatus.Experimental
public final class MobOrigin {
  private MobOrigin() {
  }

  /**
   * True when the mob spawned from a farmable source such as a spawner, an egg, breeding or a command, and
   * {@code skill} does not pay for such mobs.
   */
  public static boolean isFarmed(Skill<?> skill, EntityRef entity) {
    return Engine.bridge().world().isFarmed(skill, entity);
  }

  /**
   * True when killing the victim may pay a kill reward in {@code skill}: not farmed, not a minion or grave mob, not the
   * killer's pet.
   */
  public static boolean paysKillReward(Skill<?> skill, PlayerRef killer, EntityRef victim) {
    return Engine.bridge().world().paysKillReward(skill, killer, victim);
  }

  /**
   * True when {@code damager}, or the shooter of a projectile, is a mob that may pay {@code skill} a reward or another
   * player: never the player themself, their own pet or a farmed mob.
   */
  public static boolean realAttacker(Skill<?> skill, PlayerRef player, @Nullable EntityRef damager) {
    return damager != null && Engine.bridge().mutations().realAttacker(skill, player, damager);
  }
}
