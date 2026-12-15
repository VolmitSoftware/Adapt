package art.arcane.adapt.api.decoy;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** One live decoy. */
@ApiStatus.Experimental
public interface Decoy {
  /** Whether the owner's eye, relative to the decoy's feet, is inside its model or near plane. */
  static boolean obscuresView(double dx, double dy, double dz) {
    return dy >= -0.05D && dy <= 1.95D && dx * dx + dz * dz < 0.45D * 0.45D;
  }

  EntityRef entity();

  PlayerRef owner();

  DecoySpec spec();

  boolean active();

  int ageTicks();

  /** Candidates in the native lure goal's latest scan. */
  default List<MobRef> lured() {
    return List.of();
  }

  /** Adds ticks to the remaining life; a negative number shortens it. */
  void extend(int ticks);

  void remove();

  /** Uses the item in {@code hand} for {@code ticks}, such as a bow draw, then releases it. */
  default boolean useItem(Hand hand, int ticks) {
    return false;
  }

  /** Releases the held item immediately, for example when a guard counter interrupts a block. */
  default void stopUsingItem() {
  }

  /** Moves the body with collision and gravity, keeping the eyes on the target while sidestepping. */
  default void steer(Vec3 stride, float yaw, float pitch) {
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
