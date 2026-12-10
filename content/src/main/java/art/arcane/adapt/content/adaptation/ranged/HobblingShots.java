package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The Mastery of Web Snare, Pinning Shot and Floaters: a shot fired sneaking always pins and a shot fired mid-air always
 * levitates, each on its own cooldown.
 */
public final class HobblingShots {
  public static final Id ID = Id.adapt("ranged/hobbling_shots");
  public static final List<Id> MEMBERS = List.of(RangedWebBomb.ID, RangedPinningShot.ID, RangedFloaters.ID);
  private static final ProjectileMemo<Boolean> SNEAKING = ProjectileMemo.create();
  private static final ProjectileMemo<Boolean> AIRBORNE = ProjectileMemo.create();

  private HobblingShots() {
  }

  /** Whether {@code shooter} looses mid-air with the Mastery, which levitates whatever the sneak preference says. */
  static boolean midAir(Adaptation<?> source, PlayerRef shooter) {
    return !shooter.isOnGround() && source.mastery(shooter, ID);
  }

  /** Remembers how {@code shot} was fired: sneaking for Pinning Shot, mid-air for Floaters. */
  static void fired(Adaptation<?> source, PlayerRef shooter, ProjectileRef shot) {
    if (!source.mastery(shooter, ID)) {
      return;
    }
    if (source instanceof RangedPinningShot && shooter.isSneaking()) {
      SNEAKING.set(shot, true);
    } else if (source instanceof RangedFloaters && !shooter.isOnGround()) {
      AIRBORNE.set(shot, true);
    }
  }

  /**
   * Whether {@code shot} lands its effect for sure, spending the owner's cooldown of {@code source} when it does:
   * Pinning Shot for a shot fired sneaking, Floaters for one fired mid-air.
   */
  static boolean sure(Adaptation<?> source, Cooldowns ready, @Nullable PlayerRef owner, ProjectileRef shot) {
    ProjectileMemo<Boolean> fired = source instanceof RangedPinningShot ? SNEAKING : AIRBORNE;
    long cooldown = ((SkillRanged.Config) source.getSkill().getConfig()).masteryHobblingCooldownMillis;
    if (owner == null || !fired.getOrDefault(shot, false) || !source.mastery(owner, ID)
        || !ready.isReady(owner.uuid(), cooldown)) {
      return false;
    }
    ready.mark(owner.uuid(), cooldown);
    return true;
  }
}
