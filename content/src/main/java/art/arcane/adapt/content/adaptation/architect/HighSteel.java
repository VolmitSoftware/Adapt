package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * The Mastery of Magic Foundation, Scaffolder, Steady Hands and Gravity Shift: the owner's temporary scaffolds and
 * foundations stand past their timer while the owner stays near them.
 */
public final class HighSteel {
  public static final Id ID = Id.adapt("architect/high_steel");
  public static final List<Id> MEMBERS = List.of(ArchitectFoundation.ID, ArchitectScaffolder.ID, ArchitectSteadyHands.ID,
      ArchitectGravityShift.ID);

  private HighSteel() {
  }

  /** Whether {@code player} owns High Steel and {@code member} is one of its adaptations. */
  static boolean owns(Adaptation<?> member, @Nullable PlayerRef player) {
    return player != null && MEMBERS.contains(member.getId()) && member.mastery(player, ID);
  }

  /**
   * Ticks until the timer of a temporary block {@code owner} raised through {@code member} is checked again, while High
   * Steel holds it because the owner is online, owns the Mastery and stands in range in the block's world; 0 when it
   * goes now. {@code heldSoFar} is how long the block has already stood past its timer; the hold ends at the cap.
   */
  static int heldTicks(Adaptation<?> member, @Nullable UUID owner, BlockRef block, int heldSoFar) {
    PlayerRef player = owner == null ? null : AdaptApi.platform().host().player(owner);
    if (player == null || !player.isOnline() || !owns(member, player)
        || !(member.getSkill() instanceof SkillArchitect skill)) {
      return 0;
    }
    Loc at = player.location();
    Loc center = block.location().add(0.5D, 0.5D, 0.5D);
    double range = skill.highSteelRange();
    int left = skill.highSteelMaxHoldTicks() - heldSoFar;
    if (left <= 0 || !at.sameWorld(center) || at.distanceSquared(center) > range * range) {
      return 0;
    }
    return Math.min(left, Math.max(1, skill.highSteelCheckTicks()));
  }
}
