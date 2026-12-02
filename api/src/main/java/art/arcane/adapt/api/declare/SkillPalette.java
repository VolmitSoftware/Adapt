package art.arcane.adapt.api.declare;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * The particles a skill's effects use in place of vanilla ones on a capable client. Shape passthrough applies it, so
 * content that emits a vanilla particle needs no change. The file form is
 * {@code assets/<namespace>/adapt_fx/palette/<skill>.json}.
 */
@ApiStatus.Experimental
public record SkillPalette(Id skill, List<Swap> swaps) {
  /** Draws {@code particle} wherever the skill emits {@code vanilla}; a null tint keeps the definition's own. */
  public record Swap(Id vanilla, Id particle, @Nullable Rgb tint) {
    public Swap {
      Objects.requireNonNull(vanilla, "vanilla");
      Objects.requireNonNull(particle, "particle");
    }
  }

  public SkillPalette {
    Objects.requireNonNull(skill, "skill");
    swaps = List.copyOf(swaps);
  }
}
