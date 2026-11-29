package art.arcane.adapt.engine.item.look;

import art.arcane.adapt.platform.value.Id;

import java.util.Objects;

/**
 * One item look: a vanilla material drawn as the texture {@code <namespace>:item/<path>} when a stack of it carries
 * custom model data {@code number}. A client with neither the pack nor the mod draws the material.
 */
public record ItemLook(Id id, Id material, LookModel model, int number) {
  /** Custom model data travels as a float on 26.x; integers stay exact up to here. */
  public static final int MAX_NUMBER = 1 << 24;

  public ItemLook {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(material, "material");
    Objects.requireNonNull(model, "model");
    if (number <= 0 || number > MAX_NUMBER) {
      throw new IllegalArgumentException("Look number out of range: " + number);
    }
  }

  /** The texture and model id, {@code <namespace>:item/<path>}. */
  public Id art() {
    return Id.of(id.namespace(), "item/" + id.path());
  }

  /** The PNG's path in a resource pack. */
  public String texturePath() {
    return "assets/" + id.namespace() + "/textures/item/" + id.path() + ".png";
  }

  /** The generated model's path in a resource pack. */
  public String modelPath() {
    return "assets/" + id.namespace() + "/models/item/" + id.path() + ".json";
  }
}
