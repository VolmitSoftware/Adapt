package art.arcane.adapt.platform.world;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * A structure a search found: where it is and which structure it is, such as {@code minecraft:village_plains} for a
 * search of the {@code minecraft:jigsaw} type.
 */
@ApiStatus.Experimental
public record LocatedStructure(Loc at, Id structure) {
  public LocatedStructure {
    Objects.requireNonNull(at, "at");
    Objects.requireNonNull(structure, "structure");
  }
}
