package art.arcane.adapt.api.world;

import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * One button of an enchanting table: slot 0 to 2, its level cost, and the enchantments it hints at. The first clue is
 * the vanilla hint; the Adapt client lists the rest in the row's tooltip.
 */
@ApiStatus.Experimental
public record EnchantOffer(int slot, int levelCost, List<Clue> clues) {
  /** One hint line; a non-null {@code icon} (an item id) is drawn beside it, such as a treasure clue. */
  public record Clue(Id enchantment, int level, @Nullable Id icon) {
    public Clue {
      Objects.requireNonNull(enchantment, "enchantment");
    }

    public Clue(Id enchantment, int level) {
      this(enchantment, level, null);
    }
  }

  public EnchantOffer {
    if (slot < 0 || slot > 2) {
      throw new IllegalArgumentException("slot must be 0 to 2");
    }
    clues = List.copyOf(clues);
  }

  /** An offer with at most one clue; a null {@code clue} hints nothing. */
  public EnchantOffer(int slot, int levelCost, @Nullable Id clue, int clueLevel) {
    this(slot, levelCost, clue == null ? List.of() : List.of(new Clue(clue, clueLevel)));
  }

  /** The vanilla hint, or null. */
  public @Nullable Id clue() {
    return clues.isEmpty() ? null : clues.get(0).enchantment();
  }

  public int clueLevel() {
    return clues.isEmpty() ? 0 : clues.get(0).level();
  }
}
