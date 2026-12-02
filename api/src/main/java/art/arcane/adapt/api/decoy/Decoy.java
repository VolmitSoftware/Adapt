package art.arcane.adapt.api.decoy;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/** One live decoy. */
@ApiStatus.Experimental
public interface Decoy {
  EntityRef entity();

  PlayerRef owner();

  DecoySpec spec();

  boolean active();

  int ageTicks();

  /** Adds ticks to the remaining life; a negative number shortens it. */
  void extend(int ticks);

  void remove();

  /** Uses the item in {@code hand} for {@code ticks}, such as a bow draw, then releases it. */
  default boolean useItem(Hand hand, int ticks) {
    return false;
  }

  default boolean swing(Hand hand) {
    return false;
  }

  /** Changes the pose it holds. */
  default boolean pose(DecoySpec.Pose pose) {
    return false;
  }

  /** Recolours the whole body after it spawned; null takes the tint off. */
  default boolean tint(@Nullable Rgb tint) {
    return false;
  }

  /** Coats the body in the texture of {@code block}, as if packed from it; null takes the coat off. */
  default boolean coat(@Nullable Id block) {
    return false;
  }

  /** Shows {@code item} in {@code hand} in place of the owner's; null shows the owner's item again. */
  default boolean hold(Hand hand, @Nullable Id item) {
    return false;
  }
}
