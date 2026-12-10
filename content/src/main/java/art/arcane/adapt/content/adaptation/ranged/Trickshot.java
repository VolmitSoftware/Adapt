package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.UUID;

/**
 * The Mastery of Ricochet Bolt, Arrow Piercing and Heartseeker: after a bounce or a pierce, the arrow slows the next
 * creature it hits as Pinning Shot does.
 */
public final class Trickshot {
  public static final Id ID = Id.adapt("ranged/trickshot");
  public static final List<Id> MEMBERS = List.of(RangedRicochetBolt.ID, RangedPiercing.ID, RangedHeartseeker.ID);
  private static final UUID WALL = new UUID(0L, 0L);
  /** The creature an arrow last passed through, or {@link #WALL} after a bounce, while its slow waits for the next hit. */
  private static final ProjectileMemo<UUID> PASSED = ProjectileMemo.create();

  private Trickshot() {
  }

  /** Loads the slow onto {@code copy}, the arrow a bounce of {@code shooter}'s relaunched. */
  static void bounced(Adaptation<?> source, PlayerRef shooter, ProjectileRef copy) {
    if (source.mastery(shooter, ID)) {
      PASSED.set(copy, WALL);
    }
  }

  /** Loads the slow onto {@code next}, the arrow a Heartseeker pass of {@code shooter}'s sent on through {@code through}. */
  static void passed(Adaptation<?> source, PlayerRef shooter, ProjectileRef next, LivingRef through) {
    if (source.mastery(shooter, ID)) {
      PASSED.set(next, through.uuid());
    }
  }

  /**
   * An {@code arrow} of {@code shooter}'s striking {@code target}: a slow waiting from an earlier bounce or pierce lands,
   * and with {@code pierced} the pierce through this target loads the next. Safe to call twice for one hit.
   */
  public static void hit(PlayerRef shooter, ProjectileRef arrow, LivingRef target, boolean pierced) {
    UUID passed = PASSED.get(arrow);
    if (passed != null && !passed.equals(target.uuid())) {
      PASSED.remove(arrow);
      if (AdaptApi.content().adaptation(RangedPinningShot.ID).orElse(null) instanceof RangedPinningShot pinning
          && pinning.canDamageTarget(shooter, target)) {
        int level = Math.max(1, pinning.getActiveLevel(shooter));
        RangedSnares.pin(pinning, target, pinning.getAmplifier(level), pinning.getDurationTicks(level));
      }
    }
    if (pierced) {
      PASSED.set(arrow, target.uuid());
    }
  }
}
