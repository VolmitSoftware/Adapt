package art.arcane.adapt.api.input;

import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/** A plain default key by its vanilla name, such as {@code key.keyboard.up}, with an optional modifier. */
@ApiStatus.Experimental
public record KeyDefault(String key, KeyModifier modifier) {
  public KeyDefault {
    Objects.requireNonNull(key, "key");
    Objects.requireNonNull(modifier, "modifier");
  }

  public static KeyDefault of(String key) {
    return new KeyDefault(key, KeyModifier.NONE);
  }

  public static KeyDefault shift(String key) {
    return new KeyDefault(key, KeyModifier.SHIFT);
  }
}
