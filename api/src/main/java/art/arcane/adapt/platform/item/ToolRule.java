package art.arcane.adapt.platform.item;

import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * One rule of an item's tool behaviour: for blocks in the tag {@code blocks}, the mining {@code speed} (null keeps the
 * default) and whether the item is the correct tool for drops (null leaves that to later rules).
 */
@ApiStatus.Experimental
public record ToolRule(Id blocks, @Nullable Float speed, @Nullable Boolean correctForDrops) {
  public ToolRule {
    Objects.requireNonNull(blocks, "blocks");
  }

  /** Mines blocks in {@code tag} at {@code speed} and drops them. */
  public static ToolRule minesAndDrops(Id tag, float speed) {
    return new ToolRule(tag, speed, true);
  }

  /** Never drops blocks in {@code tag}, such as {@code minecraft:incorrect_for_wooden_tool}. */
  public static ToolRule deniesDrops(Id tag) {
    return new ToolRule(tag, null, false);
  }
}
