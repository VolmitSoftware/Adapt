package art.arcane.adapt.engine.item.look;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.misc.ItemLooks;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * The resource files that draw item looks, generated from the looks alone: per look its model
 * {@code <namespace>:item/<path>} over its texture, and per vanilla material one file that keeps vanilla's own art
 * except for the looks' numbers. {@link Family#LEGACY} (1.20.1, 1.21.1) overrides the material's item model with
 * {@code custom_model_data} predicates; {@link Family#MODERN} (26.x, the mod's and the pack's) replaces its item
 * definition with a {@code range_dispatch} on custom model data. A number just past a look's falls back to vanilla, so a
 * stack another plugin numbered higher keeps its vanilla art. A material vanilla does not have gets no file. The same
 * looks give the same bytes.
 */
public final class ItemLookFiles {
  private static final Gson PRETTY = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();

  /** Which asset format a client version reads. */
  public enum Family {
    LEGACY,
    MODERN
  }

  private ItemLookFiles() {
  }

  /**
   * Writes the built-in looks' files for one family below a resources folder, for the mod build.
   * <p>Usage: {@code ItemLookFiles <legacy|modern> <out dir>}.
   */
  public static void main(String[] args) throws IOException {
    if (args.length != 2) {
      throw new IllegalArgumentException("usage: ItemLookFiles <legacy|modern> <out dir>");
    }
    Family family = Family.valueOf(args[0].toUpperCase(Locale.ROOT));
    Path out = Path.of(args[1]);
    for (Map.Entry<String, byte[]> file : files(family, ItemLooks.LOOKS, VanillaItems.builtin()).entrySet()) {
      Path target = out.resolve(file.getKey());
      Files.createDirectories(target.getParent());
      Files.write(target, file.getValue());
    }
  }

  /** Every model and material file {@code looks} need in {@code family}, by resource pack path. */
  public static Map<String, byte[]> files(Family family, List<ItemLook> looks, VanillaItems vanilla) {
    TreeMap<String, byte[]> files = new TreeMap<>();
    TreeMap<Id, List<ItemLook>> byMaterial = new TreeMap<>();
    for (ItemLook look : looks) {
      byMaterial.computeIfAbsent(look.material(), (Id ignored) -> new ArrayList<>()).add(look);
    }
    for (Map.Entry<Id, List<ItemLook>> material : byMaterial.entrySet()) {
      List<ItemLook> sorted = new ArrayList<>(material.getValue());
      sorted.sort(Comparator.comparingInt(ItemLook::number));
      String item = material.getKey().path();
      JsonObject file = !material.getKey().isMinecraft() ? null
          : family == Family.MODERN ? definition(item, sorted, vanilla) : overrides(item, sorted, vanilla);
      if (file == null) {
        continue;
      }
      String folder = family == Family.MODERN ? "items/" : "models/item/";
      files.put("assets/minecraft/" + folder + item + ".json", bytes(file));
      for (ItemLook look : sorted) {
        files.put(look.modelPath(), bytes(model(look)));
      }
    }
    return files;
  }

  /** The model of one look: its parent and its texture as layer 0. */
  public static JsonObject model(ItemLook look) {
    JsonObject model = new JsonObject();
    model.addProperty("parent", look.model().parent());
    JsonObject textures = new JsonObject();
    textures.addProperty("layer0", look.art().toString());
    model.add("textures", textures);
    return model;
  }

  private static JsonObject definition(String item, List<ItemLook> looks, VanillaItems vanilla) {
    JsonObject definition = vanilla.definition(item);
    if (definition == null) {
      return null;
    }
    JsonElement fallback = definition.get("model");
    JsonArray entries = new JsonArray();
    for (int index = 0; index < looks.size(); index++) {
      ItemLook look = looks.get(index);
      JsonObject art = new JsonObject();
      art.addProperty("type", "minecraft:model");
      art.addProperty("model", look.art().toString());
      entries.add(entry(look.number(), art));
      if (index + 1 == looks.size() || looks.get(index + 1).number() != look.number() + 1) {
        entries.add(entry(look.number() + 1, fallback.deepCopy()));
      }
    }
    JsonObject dispatch = new JsonObject();
    dispatch.addProperty("type", "minecraft:range_dispatch");
    dispatch.addProperty("property", "minecraft:custom_model_data");
    dispatch.addProperty("index", 0);
    dispatch.add("entries", entries);
    dispatch.add("fallback", fallback);
    JsonObject generated = new JsonObject();
    generated.add("model", dispatch);
    for (Map.Entry<String, JsonElement> extra : definition.entrySet()) {
      if (!"model".equals(extra.getKey())) {
        generated.add(extra.getKey(), extra.getValue());
      }
    }
    return generated;
  }

  private static JsonObject entry(int threshold, JsonElement model) {
    JsonObject entry = new JsonObject();
    entry.addProperty("threshold", threshold);
    entry.add("model", model);
    return entry;
  }

  private static JsonObject overrides(String item, List<ItemLook> looks, VanillaItems vanilla) {
    JsonObject model = vanilla.model(item);
    if (model == null) {
      return null;
    }
    JsonArray overrides = model.has("overrides") ? model.getAsJsonArray("overrides") : new JsonArray();
    for (int index = 0; index < looks.size(); index++) {
      ItemLook look = looks.get(index);
      overrides.add(override(look.number(), look.art().toString()));
      if (index + 1 == looks.size() || looks.get(index + 1).number() != look.number() + 1) {
        overrides.add(override(look.number() + 1, "minecraft:item/" + item));
      }
    }
    model.add("overrides", overrides);
    return model;
  }

  private static JsonObject override(int number, String model) {
    JsonObject predicate = new JsonObject();
    predicate.addProperty("custom_model_data", number);
    JsonObject override = new JsonObject();
    override.add("predicate", predicate);
    override.addProperty("model", model);
    return override;
  }

  private static byte[] bytes(JsonObject json) {
    return (PRETTY.toJson(json) + "\n").getBytes(StandardCharsets.UTF_8);
  }
}
