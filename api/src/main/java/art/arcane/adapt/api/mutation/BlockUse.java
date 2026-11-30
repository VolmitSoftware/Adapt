package art.arcane.adapt.api.mutation;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * One run of a signature for a mutation ability.
 *
 * @param player     the player the run is for
 * @param adaptation the ability that runs; its level and preferences are the player's
 * @param slot       the pair and ability slot
 * @param level      the player's level in it
 * @param target     the living target the signature fired with, or null
 * @param at         the location the signature fired with, or null
 */
@ApiStatus.Experimental
public record BlockUse(PlayerRef player, Adaptation<?> adaptation, MutationSlot slot, int level,
                       @Nullable LivingRef target, @Nullable Loc at) {
  public BlockUse {
    Objects.requireNonNull(player, "player");
    Objects.requireNonNull(adaptation, "adaptation");
    Objects.requireNonNull(slot, "slot");
  }

  /** 0 at level 1, 1 at the ability's top level, in a line between; always 1 for a single-level ability. */
  public double power() {
    int maxLevel = adaptation.getMaxLevel();
    return maxLevel <= 1 ? 1D : Math.min(1D, Math.max(0D, (level - 1D) / (maxLevel - 1D)));
  }

  /** {@code atFirstLevel} at level 1, rising in a line to {@code atTopLevel} at the top level. */
  public double scaled(double atFirstLevel, double atTopLevel) {
    return atFirstLevel + ((atTopLevel - atFirstLevel) * power());
  }

  /** The two skills of the mutation; {@code slot().pair()}. */
  public SkillPair pair() {
    return slot.pair();
  }

  /** Which of the three abilities runs; {@code slot().ability()}. */
  public AbilitySlot ability() {
    return slot.ability();
  }

  /** Where the effect is centred: the given location, else the target, else the player. */
  public Loc center() {
    if (at != null) {
      return at;
    }
    return target != null ? target.location() : player.location();
  }
}
