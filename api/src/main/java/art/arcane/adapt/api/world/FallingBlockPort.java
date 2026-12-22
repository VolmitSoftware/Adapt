package art.arcane.adapt.api.world;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Falling block entities spawned without touching the block at their position. A falling block that lands places its
 * block like vanilla; callers that must not leave blocks cancel the block change or remove the entity first. Where
 * {@link #available()} is false spawn is null.
 */
@ApiStatus.Experimental
public interface FallingBlockPort {
  FallingBlockPort NONE = new FallingBlockPort() {
  };

  static FallingBlockPort current() {
    return Engine.port(FallingBlockPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  /**
   * Spawns a falling {@code state} at {@code at}. Without {@code dropItem} it never drops an item when it breaks on
   * landing; without {@code hurtEntities} it deals no damage where it lands (anvils, dripstone). Null when the world
   * refused it.
   */
  default @Nullable EntityRef spawn(Loc at, BlockStateRef state, boolean dropItem, boolean hurtEntities) {
    return null;
  }
}
