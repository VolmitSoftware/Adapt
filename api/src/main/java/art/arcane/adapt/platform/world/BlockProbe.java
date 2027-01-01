package art.arcane.adapt.platform.world;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/**
 * Live test of a world's blocks against a state filter, for one sweep on the owning thread within one tick. The caller
 * checks that the chunk is owned and loaded; the probe never loads one. True also means the platform cannot tell.
 */
@ApiStatus.Internal
public interface BlockProbe {
  /**
   * A probe of {@code world}, or null when its platform cannot read chunk sections directly. {@code filter} is asked
   * once per block state, so its answer may depend on nothing else.
   */
  static @Nullable BlockProbe of(WorldRef world, Predicate<BlockStateRef> filter) {
    return world instanceof Source source ? source.blockProbe(filter) : null;
  }

  /** False only when no block of the section matches right now. The section Y is a block Y shifted right by four. */
  boolean sectionMayMatch(int chunkX, int sectionY, int chunkZ);

  /** Whether the block matches right now. */
  boolean matches(int x, int y, int z);

  /** A world that can read its chunk sections directly. */
  interface Source {
    /** See {@link BlockProbe#of}. */
    @Nullable BlockProbe blockProbe(Predicate<BlockStateRef> filter);
  }
}
