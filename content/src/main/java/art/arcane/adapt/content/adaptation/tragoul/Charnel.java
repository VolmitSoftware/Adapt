package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Corpse Explosion, Corpse Lances, Plague Bearer and Globe of Pain: a lance hits a mob a corpse blast
 * already hit harder.
 */
public final class Charnel {
  public static final Id ID = Id.adapt("tragoul/charnel");
  public static final List<Id> MEMBERS = List.of(TragoulCorpseExplosion.ID, TragoulLance.ID, TragoulPlagueBearer.ID, TragoulGlobe.ID);

  private Charnel() {
  }

  /** The damage a lance of {@code owner}'s deals {@code target}: {@code damage}, times the Mastery's factor on a mob a nova has hit. Call on the target's thread. */
  static double lance(TragoulLance lance, PlayerRef owner, LivingRef target, double damage) {
    if (!lance.mastery(owner, ID) || !target.data().has(TragoulNova.NOVA_KEY)) {
      return damage;
    }
    return damage * Math.max(1D, lance.getConfig().masteryCharnelBlastedFactor);
  }
}
