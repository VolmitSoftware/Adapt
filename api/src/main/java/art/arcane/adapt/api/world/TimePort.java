package art.arcane.adapt.api.world;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;

/**
 * Tick scaling: extra ticks for acceleration, skipped ticks for slow and freeze. Blocks need
 * {@code BLOCK_TICK_ACCELERATION} and entities {@code ENTITY_TICK_SCALING}; without them every call reports false and
 * content keeps its timer edits and potions.
 */
@ApiStatus.Experimental
public interface TimePort {
  TimePort NONE = new TimePort() {
  };

  static TimePort current() {
    return Engine.port(TimePort.class, NONE);
  }

  default boolean blocksAvailable() {
    return false;
  }

  default boolean entitiesAvailable() {
    return false;
  }

  /**
   * Runs the block's ticker {@code factor} times per tick and gives it extra random ticks, for {@code ticks}. False
   * for an exempt block or one that does not tick.
   */
  default boolean accelerate(BlockRef block, double factor, int ticks) {
    return false;
  }

  /** The factor the block runs at now; 1 when it is not accelerated. */
  default double factor(BlockRef block) {
    return 1.0D;
  }

  /** Whether the block or its block entity type is in the exempt tag. */
  default boolean exempt(BlockRef block) {
    return false;
  }

  /** Scales the entity's ticks for {@code ticks}: above 1 is faster, below 1 slower, 0 frozen. */
  default boolean scale(EntityRef entity, double factor, int ticks) {
    return false;
  }

  default double factor(EntityRef entity) {
    return 1.0D;
  }

  default void clear(EntityRef entity) {
  }

  /**
   * Scales fluid ticks within {@code radius} of {@code center} for {@code ticks}: 0 stops flow and the surface,
   * drips and bubbles on clients, above 1 speeds flow. A later call over the same spot replaces it.
   */
  default boolean scaleFluids(Loc center, double radius, double factor, int ticks) {
    return false;
  }

  /** The fluid factor at the spot; 1 when no fluid scale covers it. */
  default double fluidFactor(Loc at) {
    return 1.0D;
  }
}
