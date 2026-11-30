package art.arcane.adapt.api.content;

import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * An item as a guide page draws it: the vanilla {@code material}, the item look {@code look} it wears when it has one
 * (an id an asset bundle or Adapt itself ships), its {@code name} (null for the material's own name) and {@code count}.
 *
 * @param material the vanilla item, such as {@code minecraft:iron_block}
 * @param look     the item look, or null for the plain material
 * @param name     the name shown in its tooltip, or null for the material's name
 * @param count    how many, 1 or more
 */
@ApiStatus.Experimental
public record GuideItem(Id material, @Nullable Id look, @Nullable Text name, int count) {
  public GuideItem {
    Objects.requireNonNull(material, "material");
    if (count < 1 || count > 99) {
      throw new IllegalArgumentException("guide item count must be 1..99: " + count);
    }
  }

  /** One plain vanilla item under its own name. */
  public static GuideItem of(Id material) {
    return new GuideItem(material, null, null, 1);
  }

  /** One item wearing the look {@code look}, named {@code name}. */
  public static GuideItem of(Id material, Id look, Text name) {
    return new GuideItem(material, Objects.requireNonNull(look, "look"), Objects.requireNonNull(name, "name"), 1);
  }

  /** This item, {@code amount} of it. */
  public GuideItem times(int amount) {
    return new GuideItem(material, look, name, amount);
  }
}
