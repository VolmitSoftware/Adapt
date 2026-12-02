package art.arcane.adapt.api.world;

import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

/** A surface one player can stand on. */
@ApiStatus.Experimental
public interface Surface {
  Id key();

  boolean active();

  /** Makes the top of this cell solid for the player; for {@link SurfaceSpec.Medium#CELLS} surfaces. */
  void add(BlockPos cell);

  void remove(BlockPos cell);

  void end();
}
