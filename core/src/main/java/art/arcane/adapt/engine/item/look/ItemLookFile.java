package art.arcane.adapt.engine.item.look;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.misc.ItemLooks;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;

/**
 * An addon's look file, {@code looks/<path>.json} in its asset bundle:
 * {@code {"material": "minecraft:stick", "model": "handheld"}}, {@code model} optional ({@code generated} by default).
 * Its texture is {@code textures/item/<path>.png} in the same bundle and its number {@link ItemLooks#addonNumber}.
 */
public final class ItemLookFile {
  private ItemLookFile() {
  }

  /** The look {@code id} the file holds; throws {@link IllegalArgumentException} naming what is wrong. */
  public static ItemLook parse(Id id, byte[] bytes) {
    JsonObject root;
    try {
      JsonElement parsed = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
      if (!parsed.isJsonObject()) {
        throw new IllegalArgumentException("a look file must be a JSON object");
      }
      root = parsed.getAsJsonObject();
    } catch (JsonParseException broken) {
      throw new IllegalArgumentException("it is not JSON: " + broken.getMessage());
    }
    JsonElement material = root.get("material");
    if (material == null || !material.isJsonPrimitive()) {
      throw new IllegalArgumentException("a look file needs a \"material\"");
    }
    Id parsedMaterial = Id.tryParse(material.getAsString());
    if (parsedMaterial == null) {
      throw new IllegalArgumentException("\"" + material.getAsString() + "\" is not an item id");
    }
    JsonElement model = root.get("model");
    LookModel kind = model == null ? LookModel.GENERATED : LookModel.named(model.getAsString());
    return new ItemLook(id, parsedMaterial, kind, ItemLooks.addonNumber(id));
  }
}
