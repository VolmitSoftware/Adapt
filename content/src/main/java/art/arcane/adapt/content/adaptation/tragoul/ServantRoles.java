package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.UUID;

/** The numbers and geometry behind each servant role. */
public final class ServantRoles {
  /** Cosine of the half-angle a guard's shield covers: 60 degrees either side of where it faces. */
  static final double SHIELD_HALF_ANGLE_COS = 0.5D;
  private static final double RETREAT_STEP = 6D;

  private ServantRoles() {
  }

  /** The player a skeletal servant belongs to, so its hits can be credited to them; null for anything else. */
  public static @Nullable UUID owner(EntityRef servant) {
    return TragoulSkeletalServant.getServantOwnerId(servant);
  }

  /**
   * One role's shift from the plain servant.
   *
   * @param healthMultiplier   max health against the plain servant's
   * @param meleeMultiplier    melee attack damage against the plain servant's
   * @param arrowMultiplier    arrow damage against a plain archer's
   * @param armorChance        chance per armor slot to spawn wearing a piece
   * @param speedMultiplier    movement speed against a plain skeleton's
   * @param reachMultiplier    target search radius and follow range against the plain servant's
   * @param frontBlockFraction share of a hit from the front the shield stops
   * @param followUpFraction   share of a landed melee hit struck again half a vanilla swing later
   */
  record Profile(double healthMultiplier, double meleeMultiplier, double arrowMultiplier, double armorChance,
                 double speedMultiplier, double reachMultiplier, double frontBlockFraction, double followUpFraction) {
  }

  static Profile profile(ServantRole role, TragoulSkeletalServant.Config config) {
    return switch (role) {
      case GUARD -> new Profile(config.guardHealthMultiplier, config.guardDamageMultiplier, 1D,
          clamp01(config.guardArmorChance), 1D, 1D, clamp01(config.guardFrontBlockFraction), 0D);
      case BOWMAN -> new Profile(config.bowmanHealthMultiplier, 1D, config.bowmanArrowDamageMultiplier,
          clamp01(config.bowmanArmorChance), 1D, 1D, 0D, 0D);
      case BERSERKER -> new Profile(config.berserkerHealthMultiplier, config.berserkerDamageMultiplier, 1D,
          clamp01(config.berserkerArmorChance), config.berserkerSpeedMultiplier, Math.max(1D, config.berserkerChaseMultiplier),
          0D, clamp01(config.berserkerFollowUpFraction));
    };
  }

  /** The lowest slot, counted from 0, that no living servant holds. */
  static int freeSlot(Collection<Integer> occupied) {
    int slot = 0;
    while (occupied.contains(slot)) {
      slot++;
    }
    return slot;
  }

  /** True when {@code attacker} stands within the shield's arc in front of {@code defender}. */
  static boolean inFront(Loc defender, Loc attacker) {
    double dx = attacker.x() - defender.x();
    double dz = attacker.z() - defender.z();
    double length = Math.sqrt((dx * dx) + (dz * dz));
    if (length < 1.0e-6D) {
      return true;
    }
    double yaw = Math.toRadians(defender.yaw());
    double facingX = -Math.sin(yaw);
    double facingZ = Math.cos(yaw);
    return ((facingX * dx) + (facingZ * dz)) / length >= SHIELD_HALF_ANGLE_COS;
  }

  /** True when a guard at {@code distanceSquared} from its owner has strayed past {@code radius}. */
  static boolean strayed(double distanceSquared, double radius) {
    return radius > 0D && Double.isFinite(distanceSquared) && distanceSquared > radius * radius;
  }

  /** True when a bowman's target at {@code distanceSquared} has closed inside {@code distance}. */
  static boolean crowded(double distanceSquared, double distance) {
    return distance > 0D && Double.isFinite(distanceSquared) && distanceSquared < distance * distance;
  }

  /** A point a few blocks from {@code here}, straight away from {@code threat}. */
  static Loc retreatFrom(Loc here, Loc threat) {
    double dx = here.x() - threat.x();
    double dz = here.z() - threat.z();
    double length = Math.sqrt((dx * dx) + (dz * dz));
    if (length < 1.0e-6D) {
      dx = 1D;
      dz = 0D;
      length = 1D;
    }
    return here.add((dx / length) * RETREAT_STEP, 0D, (dz / length) * RETREAT_STEP);
  }

  private static double clamp01(double value) {
    return Double.isFinite(value) ? Math.min(1D, Math.max(0D, value)) : 0D;
  }
}
