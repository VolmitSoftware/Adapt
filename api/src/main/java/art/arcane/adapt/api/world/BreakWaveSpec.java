package art.arcane.adapt.api.world;

import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * The pace of a staged break: {@code blocksPerTick} blocks start each tick and each shows destroy stages for
 * {@code stageTicks} before the server breaks it. {@code onBreak} runs for each block in place of a plain break, so
 * content applies its own drops and rules; null breaks as the player would.
 */
@ApiStatus.Experimental
public record BreakWaveSpec(int blocksPerTick, int stageTicks, @Nullable Consumer<BlockRef> onBreak,
                            @Nullable Runnable onDone) {
  public BreakWaveSpec {
    if (blocksPerTick < 1 || stageTicks < 0) {
      throw new IllegalArgumentException("blocksPerTick must be at least 1 and stageTicks at least 0");
    }
  }
}
