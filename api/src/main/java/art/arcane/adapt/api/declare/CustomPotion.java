package art.arcane.adapt.api.declare;

import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** A potion of Adapt's own: its effects, bottle colour and, when it is brewed, its recipe. */
@ApiStatus.Experimental
public final class CustomPotion {
  private CustomPotion() {
  }

  public static Builder builder(Id id) {
    return new Builder(id);
  }

  /** Brewed by adding {@code ingredient} to a bottle of {@code basePotion}. */
  public record Recipe(Id ingredient, Id basePotion) {
    public Recipe {
      Objects.requireNonNull(ingredient, "ingredient");
      Objects.requireNonNull(basePotion, "basePotion");
    }
  }

  public record Definition(Id id, List<EffectInstance> effects, Rgb color, @Nullable Recipe recipe) {
    public Definition {
      Objects.requireNonNull(id, "id");
      effects = List.copyOf(effects);
      Objects.requireNonNull(color, "color");
    }
  }

  public static final class Builder {
    private final Id id;
    private final List<EffectInstance> effects = new ArrayList<>();
    private Rgb color = new Rgb(255, 255, 255);
    private Recipe recipe;

    private Builder(Id id) {
      this.id = Objects.requireNonNull(id, "id");
    }

    public Builder effect(EffectInstance effect) {
      effects.add(Objects.requireNonNull(effect, "effect"));
      return this;
    }

    public Builder color(Rgb value) {
      this.color = Objects.requireNonNull(value, "value");
      return this;
    }

    public Builder brewedFrom(Id ingredient, Id basePotion) {
      this.recipe = new Recipe(ingredient, basePotion);
      return this;
    }

    public Definition build() {
      return new Definition(id, effects, color, recipe);
    }
  }
}
