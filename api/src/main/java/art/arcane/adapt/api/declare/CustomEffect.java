package art.arcane.adapt.api.declare;

import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.ApiStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** A mob effect of Adapt's own with a vanilla stand-in. */
@ApiStatus.Experimental
public final class CustomEffect {
  private CustomEffect() {
  }

  public static Builder builder(Id id, Id fallbackEffect) {
    return new Builder(id, fallbackEffect);
  }

  /**
   * {@code fallbackEffect} is what an entity gets on a platform without registered content. {@code modifiers} apply
   * while the effect is on, each scaled by amplifier plus one as vanilla effects do.
   */
  public record Definition(Id id, Id fallbackEffect, EffectCategory category, Rgb color, List<Modifier> modifiers) {
    public Definition {
      Objects.requireNonNull(id, "id");
      Objects.requireNonNull(fallbackEffect, "fallbackEffect");
      Objects.requireNonNull(category, "category");
      Objects.requireNonNull(color, "color");
      modifiers = List.copyOf(modifiers);
    }
  }

  /** An attribute modifier one effect level adds. */
  public record Modifier(Id attribute, double amount, AttributeOperation operation) {
    public Modifier {
      Objects.requireNonNull(attribute, "attribute");
      Objects.requireNonNull(operation, "operation");
    }
  }

  public static final class Builder {
    private final Id id;
    private final Id fallbackEffect;
    private EffectCategory category = EffectCategory.NEUTRAL;
    private Rgb color = new Rgb(255, 255, 255);
    private final List<Modifier> modifiers = new ArrayList<>();

    private Builder(Id id, Id fallbackEffect) {
      this.id = Objects.requireNonNull(id, "id");
      this.fallbackEffect = Objects.requireNonNull(fallbackEffect, "fallbackEffect");
    }

    public Builder category(EffectCategory value) {
      this.category = Objects.requireNonNull(value, "value");
      return this;
    }

    public Builder color(Rgb value) {
      this.color = Objects.requireNonNull(value, "value");
      return this;
    }

    public Builder modifier(Id attribute, double amount, AttributeOperation operation) {
      this.modifiers.add(new Modifier(attribute, amount, operation));
      return this;
    }

    public Definition build() {
      return new Definition(id, fallbackEffect, category, color, modifiers);
    }
  }
}
