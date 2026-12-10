package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Mastery of Bastion Stance, Shield Wall and Interpose: Bastion Stance holds while sneaking without a raised
 * shield, and allies Shield Wall shelters share the blocker's knockback brace.
 */
public final class ShieldLine {
  public static final Id ID = Id.adapt("blocking/shield_line");
  public static final List<Id> MEMBERS = List.of(BlockingBastionStance.ID, BlockingShieldWall.ID, BlockingInterpose.ID);
  /** How long after a sheltered hit its knockback is braced; the knockback follows the hit within the same tick. */
  private static final long BRACE_MILLIS = 250L;

  private ShieldLine() {
  }

  /** Whether {@code p} holds Bastion Stance by sneaking alone. */
  static boolean sneakStance(BlockingBastionStance stance, PlayerRef p) {
    return p.isSneaking() && stance.mastery(p, ID);
  }

  /** Braces the knockback of the hit {@code blocker} just sheltered {@code ally} from, by the blocker's stance. */
  static void brace(BlockingShieldWall wall, PlayerRef blocker, PlayerRef ally, Map<UUID, Brace> braces) {
    if (!wall.mastery(blocker, ID)) {
      return;
    }
    for (Adaptation<?> adaptation : wall.getSkill().getAdaptations()) {
      if (adaptation instanceof BlockingBastionStance stance) {
        int level = stance.getActiveLevel(blocker);
        if (level > 0) {
          braces.put(ally.uuid(), new Brace(BlockingBastionStance.braceAmount(stance.getKnockbackReduction(level)),
              System.currentTimeMillis() + BRACE_MILLIS));
        }
        return;
      }
    }
  }

  /** The share of knockback {@code ally} resists now, spending the brace; 0 when none is waiting. */
  static double braced(Map<UUID, Brace> braces, PlayerRef ally) {
    Brace brace = braces.remove(ally.uuid());
    return brace != null && brace.until() >= System.currentTimeMillis() ? brace.amount() : 0D;
  }

  record Brace(double amount, long until) {
  }
}
