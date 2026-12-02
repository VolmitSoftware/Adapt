package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class FrostFrameRules {
  private static final double SNOWBALL_ARC = 0.2D;
  private static final double SNOWBALL_SPEED = 1.6D;
  private static final Id BLAZE = Id.minecraft("blaze");
  private static final double VANILLA_BLAZE_SNOWBALL_DAMAGE = 3D;

  private FrostFrameRules() {
  }

  static double atLevel(List<Integer> values, int level) {
    return Math.max(0, AnimusBindingRules.atLevel(values, level, 0));
  }

  static double hitDamage(double vanillaDamage, List<Integer> damageByLevel, int level) {
    return Math.max(vanillaDamage, atLevel(damageByLevel, level));
  }

  /** Damage a vanilla snowball deals to {@code victim}, for shard bolts that replace the snowball before it lands. */
  static double vanillaSnowball(Id victim) {
    return BLAZE.equals(victim) ? VANILLA_BLAZE_SNOWBALL_DAMAGE : 0D;
  }

  static boolean affects(UUID target, UUID victim, boolean hostile) {
    return hostile || victim.equals(target);
  }

  static boolean resetsImmunity(boolean extra, UUID target, UUID victim, boolean hostile) {
    return extra && affects(target, victim, hostile);
  }

  static double weatherDamage(DamageCause cause, double damage, int level, List<Double> warmMultiplierByLevel) {
    if (level < 1) {
      return damage;
    }
    return switch (cause) {
      case DROWNING -> 0D;
      case MELTING -> damage * warmMultiplier(warmMultiplierByLevel, level);
      default -> damage;
    };
  }

  static Vec3 snowballVelocity(Loc from, Loc to) {
    double dx = to.x() - from.x();
    double dy = to.y() - from.y();
    double dz = to.z() - from.z();
    double horizontal = Math.sqrt(dx * dx + dz * dz);
    Vec3 direction = new Vec3(dx, dy + horizontal * SNOWBALL_ARC, dz);
    if (direction.lengthSquared() < 1.0E-6D) {
      return new Vec3(0D, SNOWBALL_SPEED, 0D);
    }
    return direction.normalize().multiply(SNOWBALL_SPEED);
  }

  /**
   * The face of the block at {@code x}, {@code y}, {@code z} that a shot touched at {@code contact}: the axis along
   * which the contact lies farthest from the block's middle.
   */
  static Vec3 struckFace(Vec3 contact, int x, int y, int z) {
    double dx = contact.x() - (x + 0.5D);
    double dy = contact.y() - (y + 0.5D);
    double dz = contact.z() - (z + 0.5D);
    if (Math.abs(dy) >= Math.abs(dx) && Math.abs(dy) >= Math.abs(dz)) {
      return new Vec3(0D, dy < 0D ? -1D : 1D, 0D);
    }
    return Math.abs(dx) >= Math.abs(dz) ? new Vec3(dx < 0D ? -1D : 1D, 0D, 0D) : new Vec3(0D, 0D, dz < 0D ? -1D : 1D);
  }

  static boolean extraShot(int level, int bonusLevel, double chance, double roll) {
    return GolemancyRules.unlocked(level, bonusLevel) && roll < chance;
  }

  static FrostbiteState frostbite(FrostbiteState current, long now, int hits, long windowMillis, long cooldownMillis) {
    long cooldownUntil = current == null ? Long.MIN_VALUE : current.cooldownUntil();
    if (now < cooldownUntil) {
      return new FrostbiteState(List.of(), cooldownUntil, false);
    }
    List<Long> recent = new ArrayList<>(Math.max(1, hits));
    if (current != null) {
      for (long hit : current.hits()) {
        if (hit > now - windowMillis) {
          recent.add(hit);
        }
      }
    }
    recent.add(now);
    if (recent.size() >= Math.max(1, hits)) {
      return new FrostbiteState(List.of(), now + Math.max(0L, cooldownMillis), true);
    }
    return new FrostbiteState(List.copyOf(recent), cooldownUntil, false);
  }

  static int frostbiteFreezeTicks(int current, int fullyFrozenTicks, int durationTicks) {
    long frozen = fullyFrozenTicks + 2L * Math.max(1, durationTicks);
    return (int) Math.max(current, Math.min(Integer.MAX_VALUE, frozen));
  }

  static boolean expired(FrostbiteState state, long now, long windowMillis) {
    if (now < state.cooldownUntil()) {
      return false;
    }
    return state.hits().isEmpty() || state.hits().getLast() <= now - windowMillis;
  }

  static double warmMultiplier(List<Double> multiplierByLevel, int level) {
    double multiplier = AnimusBindingRules.atLevel(multiplierByLevel, level, 1D);
    return Double.isNaN(multiplier) ? 1D : Math.max(0D, multiplier);
  }

  record FrostbiteState(List<Long> hits, long cooldownUntil, boolean triggered) {
  }
}
