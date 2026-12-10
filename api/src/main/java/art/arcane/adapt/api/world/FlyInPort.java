package art.arcane.adapt.api.world;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.internal.Presentation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.ApiStatus;

/**
 * Items, blocks and experience flying to a player, entity or block spot as client-side sprites. It only draws: the
 * caller still moves the real items, places the blocks and grants the experience.
 * Where {@link #available()} is false the calls report false.
 */
@ApiStatus.Experimental
public interface FlyInPort {
  FlyInPort NONE = new FlyInPort() {
  };

  static FlyInPort current() {
    return Presentation.port(FlyInPort.class, Engine.port(FlyInPort.class, NONE));
  }

  default boolean available() {
    return false;
  }

  default boolean fly(ItemRef item, Loc from, EntityRef to, FlyInSpec spec) {
    return false;
  }

  default boolean fly(ItemRef item, Loc from, Loc to, FlyInSpec spec) {
    return false;
  }

  /** A block sprite flying to a block spot, such as a log flying into the hole it fills. */
  default boolean flyBlock(BlockStateRef block, Loc from, Loc to, FlyInSpec spec) {
    return false;
  }

  /** Experience orb sprites worth {@code experience} in total flying to {@code to}. */
  default boolean flyExperience(int experience, Loc from, EntityRef to, FlyInSpec spec) {
    return false;
  }
}
