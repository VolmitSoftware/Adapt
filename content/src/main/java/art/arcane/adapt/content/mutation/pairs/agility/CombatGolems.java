package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.golem.GolemCombat;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** The player's awake golems that fight, found through Golemancy's {@link OwnedGolems}. */
final class CombatGolems {
  private CombatGolems() {
  }

  /** Every combat golem of the player within {@code radius} of {@code center}, nearest first. */
  static List<GolemHandle> within(PlayerRef owner, Loc center, double radius) {
    return OwnedGolems.within(owner, center, radius, CombatGolems::fights);
  }

  /** Every combat golem of the player in Follow mode within {@code radius} of the player, nearest first. */
  static List<GolemHandle> following(PlayerRef owner, double radius) {
    return OwnedGolems.within(owner, owner.location(), radius,
        (GolemHandle handle) -> fights(handle) && handle.mode() == GolemMode.FOLLOW);
  }

  /** The nearest combat golem of the player within {@code radius} of the player, or null. */
  static @Nullable GolemHandle nearest(PlayerRef owner, double radius) {
    return OwnedGolems.nearest(owner, owner.location(), radius, CombatGolems::fights);
  }

  private static boolean fights(GolemHandle handle) {
    MobRef body = handle.entity();
    return body != null && body.isValid() && !body.isDead() && handle.body().fights() && GolemCombat.enabled(handle);
  }
}
