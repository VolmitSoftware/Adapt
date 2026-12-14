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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The resource files that draw item looks, generated from the looks alone: per look its model
 * {@code <namespace>:item/<path>} over its texture, and per vanilla material one file that keeps vanilla's own art
 * except for the looks' numbers. {@link Family#LEGACY} (1.20.1, 1.21.1) overrides the material's item model with
 * {@code custom_model_data} predicates; {@link Family#MODERN} (26.x) replaces its item definition with a
 * {@code range_dispatch} on custom model data. A number just past a look's falls back to vanilla, so a stack another
 * plugin numbered higher keeps its vanilla art. A material vanilla does not have gets no file. The same looks give the
 * same bytes.
 * <p>The client mod draws one release's files ({@link #files}); the resource pack, which every 26.x client reads, holds
 * the oldest 26.x release's files plus one overlay per later release with the material files whose vanilla art that
 * release changed ({@link #pack}).
 */
public final class ItemLookFiles {
  /** The pack's overlay folders: this, then the first pack format the overlay applies to. */
  public static final String OVERLAY = "adapt_items_";
  private static final Gson PRETTY = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();
  private static final String DEFINITIONS = "assets/minecraft/items/";

  /** Which asset format a client version reads. */
  public enum Family {
    LEGACY,
    MODERN
  }

  /** A pack overlay folder that applies from pack format {@code minFormat} up to the pack's highest. */
  public record Overlay(String directory, int minFormat) {
  }

  /** The pack's files, overlay folders included, and its overlays from the oldest to the newest. */
  public record Pack(Map<String, byte[]> files, List<Overlay> overlays) {
  }

  private ItemLookFiles() {
  }

  /**
   * Writes the built-in looks' files for one Minecraft release below a resources folder, for the mod build.
   * <p>Usage: {@code ItemLookFiles <minecraft version> <out dir>}.
   */
  public static void main(String[] args) throws IOException {
    if (args.length != 2) {
      throw new IllegalArgumentException("usage: ItemLookFiles <minecraft version> <out dir>");
    }
    VanillaItems vanilla = VanillaItems.builtin();
    Path out = Path.of(args[1]);
    for (Map.Entry<String, byte[]> file : files(vanilla.release(args[0]), ItemLooks.drawn(), vanilla).entrySet()) {
      Path target = out.resolve(file.getKey());
      Files.createDirectories(target.getParent());
      Files.write(target, file.getValue());
    }
  }

  /**
   * Every model and material file {@code looks} need on {@code release}, by resource pack path. Where two looks share
   * a model path the earlier one's model is written.
   */
  public static Map<String, byte[]> files(VanillaItems.Release release, List<ItemLook> looks, VanillaItems vanilla) {
    TreeMap<String, byte[]> files = new TreeMap<>();
    Set<Id> drawn = new HashSet<>();
    for (Map.Entry<Id, List<ItemLook>> material : byMaterial(looks).entrySet()) {
      String item = material.getKey().path();
      JsonObject file = null;
      if (material.getKey().isMinecraft() && release.family() == Family.MODERN) {
        JsonObject vanillaDefinition = vanilla.definition(item, release);
        file = vanillaDefinition == null ? null : definition(material.getValue(), vanillaDefinition);
      } else if (material.getKey().isMinecraft()) {
        file = overrides(item, material.getValue(), vanilla.model(item, release));
      }
      if (file != null) {
        String folder = release.family() == Family.MODERN ? DEFINITIONS : "assets/minecraft/models/item/";
        files.put(folder + item + ".json", bytes(file));
        drawn.add(material.getKey());
      }
    }
    for (ItemLook look : looks) {
      if (drawn.contains(look.material())) {
        files.putIfAbsent(look.modelPath(), bytes(model(look)));
      }
    }
    return files;
  }

  /**
   * The resource pack's files for {@code looks}: {@link #files} on the oldest 26.x release, then for each later release
   * an overlay holding the definitions of the materials whose vanilla definition changed in that release. The overlays
   * are listed oldest first, so on a client where several apply the newest one wins.
   */
  public static Pack pack(List<ItemLook> looks, VanillaItems vanilla) {
    List<VanillaItems.Release> releases = vanilla.releases(Family.MODERN);
    TreeMap<String, byte[]> files = new TreeMap<>(files(releases.get(0), looks, vanilla));
    List<Overlay> overlays = new ArrayList<>();
    TreeMap<Id, List<ItemLook>> byMaterial = byMaterial(looks);
    Set<Id> drawn = new HashSet<>();
    for (int index = 1; index < releases.size(); index++) {
      VanillaItems.Release release = releases.get(index);
      Overlay overlay = new Overlay(OVERLAY + release.format(), release.format());
      for (Map.Entry<Id, List<ItemLook>> material : byMaterial.entrySet()) {
        String item = material.getKey().path();
        JsonObject now = material.getKey().isMinecraft() ? vanilla.definition(item, release) : null;
        if (now != null && !now.equals(vanilla.definition(item, releases.get(index - 1)))) {
          files.put(overlay.directory() + "/" + DEFINITIONS + item + ".json", bytes(definition(material.getValue(), now)));
          drawn.add(material.getKey());
          if (!overlays.contains(overlay)) {
            overlays.add(overlay);
          }
        }
      }
    }
    for (ItemLook look : looks) {
      if (drawn.contains(look.material())) {
        files.putIfAbsent(look.modelPath(), bytes(model(look)));
      }
    }
    return new Pack(files, overlays);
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

  private static JsonObject definition(List<ItemLook> looks, JsonObject definition) {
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

  /** The looks by material, each material's sorted by number. */
  private static TreeMap<Id, List<ItemLook>> byMaterial(List<ItemLook> looks) {
    TreeMap<Id, List<ItemLook>> byMaterial = new TreeMap<>();
    for (ItemLook look : looks) {
      byMaterial.computeIfAbsent(look.material(), (Id ignored) -> new ArrayList<>()).add(look);
    }
    for (List<ItemLook> sorted : byMaterial.values()) {
      sorted.sort(Comparator.comparingInt(ItemLook::number));
    }
    return byMaterial;
  }

  private static JsonObject entry(int threshold, JsonElement model) {
    JsonObject entry = new JsonObject();
    entry.addProperty("threshold", threshold);
    entry.add("model", model);
    return entry;
  }

  private static JsonObject overrides(String item, List<ItemLook> looks, JsonObject model) {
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
