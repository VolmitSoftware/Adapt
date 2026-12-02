package art.arcane.adapt.api.projectile;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.List;
import java.util.Optional;

/**
 * Thrown items and blocks as real entities with spin, arc, pierce and return flight. Where {@link #available()} is
 * false every throw is empty and content keeps its existing projectile code.
 */
@ApiStatus.Experimental
public interface ThrownPort {
  ThrownPort NONE = new ThrownPort() {
  };

  static ThrownPort current() {
    return Engine.port(ThrownPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  default Optional<Thrown> throwItem(EntityRef thrower, ItemRef item, Loc from, Vec3 velocity, ThrownSpec spec) {
    return Optional.empty();
  }

  default Optional<Thrown> throwBlock(EntityRef thrower, BlockStateRef block, Loc from, Vec3 velocity,
                                      ThrownSpec spec) {
    return Optional.empty();
  }

  /** Several blocks moving as one rigid piece; {@code offsets} are block offsets from {@code from}. */
  default Optional<Thrown> throwBlocks(EntityRef thrower, List<BlockStateRef> blocks, List<Vec3> offsets, Loc from,
                                       Vec3 velocity, ThrownSpec spec) {
    return Optional.empty();
  }

  /**
   * Throws a living entity as the body: it keeps its own model and AI, spins and arcs by {@code spec}, and is set
   * down where it lands. Golems, mobs and players can be thrown.
   */
  default Optional<Thrown> throwEntity(EntityRef thrower, EntityRef body, Vec3 velocity, ThrownSpec spec) {
    return Optional.empty();
  }

  /** Lifts a dropped item and flies it back to {@code to} as a thrown entity, spinning along the way. */
  default Optional<Thrown> recallItem(ItemEntityRef item, EntityRef to, ThrownSpec spec) {
    return Optional.empty();
  }
}
