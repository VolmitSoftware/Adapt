package art.arcane.adapt.bukkit.platform.entity;

import art.arcane.adapt.AdaptLog;
import art.arcane.adapt.bukkit.brain.BrainTargets;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;

/**
 * Loads the server brain targeting once. A linkage failure, at load or on a later call, turns it off for the rest of the
 * run; targets then go through {@link Mob#setTarget} alone and brain-driven mobs ignore them.
 */
final class BukkitBrainTargets {
  private static volatile BrainTargets targets = load();

  private BukkitBrainTargets() {
  }

  static void setTarget(Mob mob, LivingEntity target) {
    BrainTargets loaded = targets;
    if (loaded != null) {
      try {
        loaded.setTarget(mob, target);
        return;
      } catch (LinkageError failure) {
        disable(failure);
      }
    }
    mob.setTarget(target);
  }

  private static BrainTargets load() {
    try {
      return (BrainTargets) Class.forName(BrainTargets.IMPLEMENTATION, true, BukkitBrainTargets.class.getClassLoader())
          .getConstructor()
          .newInstance();
    } catch (ReflectiveOperationException | LinkageError failure) {
      disable(failure);
      return null;
    }
  }

  private static void disable(Throwable failure) {
    targets = null;
    AdaptLog.warn("Brain-driven mobs ignore Adapt's targets on this server build", failure);
  }
}
