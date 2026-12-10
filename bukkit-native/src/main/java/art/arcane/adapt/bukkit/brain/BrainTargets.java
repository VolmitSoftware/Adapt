package art.arcane.adapt.bukkit.brain;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;

/**
 * Sets mob targets so brain-driven mobs (axolotls, piglins, hoglins, wardens, frogs, breezes and the rest) act on them:
 * those mobs read their attack target from brain memory and ignore the target {@link Mob#setTarget} writes. The
 * implementation is compiled against the server and loaded reflectively.
 */
public interface BrainTargets {
  /** Implementation class, loaded by name so an unsupported server only loses brain targets. */
  String IMPLEMENTATION = "art.arcane.adapt.bukkit.brain.server.ServerBrainTargets";

  /**
   * {@link Mob#setTarget} for mobs without an attack target memory. For brain mobs one target event is posted and the
   * memory takes whatever target it left; a cancelled event leaves the brain alone.
   */
  void setTarget(Mob mob, LivingEntity target);
}
