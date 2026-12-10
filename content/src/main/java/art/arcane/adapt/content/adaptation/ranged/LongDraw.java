package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/**
 * The Mastery of Force Shot, Heavy Draw and Trajectory Sight: a full draw held long enough flies straight down the aim,
 * and Heavy Draw no longer slows it.
 */
public final class LongDraw {
  public static final Id ID = Id.adapt("ranged/long_draw");
  public static final List<Id> MEMBERS = List.of(RangedForce.ID, RangedHeavyDraw.ID, RangedTrajectorySight.ID);
  private static final ProjectileMemo<Boolean> DRAWN = ProjectileMemo.create();

  private LongDraw() {
  }

  /** Straightens {@code arrow} along the shooter's aim when the draw was held {@code heldPastFull} past full draw. */
  public static void loose(Skill<?> ranged, PlayerRef shooter, ProjectileRef arrow, long heldPastFull) {
    if (!ranged.mastery(shooter, ID) || heldPastFull < ((SkillRanged.Config) ranged.getConfig()).masteryLongDrawHoldMillis) {
      return;
    }
    DRAWN.set(arrow, true);
    Vec3 aim = shooter.location().direction();
    if (aim.lengthSquared() > 1.0E-6D) {
      arrow.setVelocity(aim.normalize().multiply(arrow.velocity().length()));
    }
  }

  /** The capstone: a Called Shot {@code arrow} keeps Heavy Draw's damage but not its slowdown. */
  public static void called(ProjectileRef arrow) {
    DRAWN.set(arrow, true);
  }

  /** Whether {@code projectile} was loosed from a Long Draw or as a capstone Called Shot: Heavy Draw keeps its damage but not its slowdown. */
  static boolean drawn(ProjectileRef projectile) {
    return DRAWN.getOrDefault(projectile, false);
  }
}
