package art.arcane.adapt.engine.item.look;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Vanilla's own art for every item, which a generated item look falls back to: the 1.20.1/1.21.1 item models and the
 * 26.x item definitions of every client release Adapt supports, read from {@value #RESOURCE} (written by the pack
 * project's {@code vanillaItems} task). The oldest release of each family is stored whole, every later one only with
 * the files it adds, changes or drops; the Bukkit jar's copy holds the 26.x releases only. A file that only names its own
 * texture or block model is stored as one word:
 * {@code item}, {@code handheld} or {@code block}.
 */
public final class VanillaItems {
  public static final String RESOURCE = "art/arcane/adapt/engine/item/look/vanilla-items.json";
  public static final String LEGACY = "legacy";
  public static final String MODERN = "modern";
  public static final String VERSION = "version";
  public static final String FORMAT = "format";
  public static final String ITEMS = "items";
  private static final Gson COMPACT = new GsonBuilder().disableHtmlEscaping().create();
  private static final String ITEM = "item";
  private static final String HANDHELD = "handheld";
  private static final String BLOCK = "block";
  private static volatile VanillaItems builtin;

  /** One client release: its Minecraft version, its resource pack format and the asset format it reads. */
  public record Release(String version, int format, ItemLookFiles.Family family) {
  }

  /** A release and the files it adds, changes or drops (as JSON null) against the release before it. */
  private record Stage(Release release, JsonObject items) {
  }

  private final List<Stage> stages;

  private VanillaItems(List<Stage> stages) {
    this.stages = List.copyOf(stages);
  }

  /** The snapshot on the class path. */
  public static VanillaItems builtin() {
    VanillaItems known = builtin;
    if (known == null) {
      try (InputStream stream = VanillaItems.class.getClassLoader().getResourceAsStream(RESOURCE)) {
        if (stream == null) {
          throw new IllegalStateException("Missing " + RESOURCE);
        }
        known = read(stream);
      } catch (IOException failure) {
        throw new UncheckedIOException("Cannot read " + RESOURCE, failure);
      }
      builtin = known;
    }
    return known;
  }

  public static VanillaItems read(InputStream stream) throws IOException {
    JsonObject root = JsonParser.parseString(new String(stream.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
    List<Stage> stages = new ArrayList<>();
    stages(root.getAsJsonArray(LEGACY), ItemLookFiles.Family.LEGACY, stages);
    stages(root.getAsJsonArray(MODERN), ItemLookFiles.Family.MODERN, stages);
    return new VanillaItems(stages);
  }

  private static void stages(JsonArray releases, ItemLookFiles.Family family, List<Stage> stages) {
    if (releases == null) {
      return;
    }
    for (JsonElement element : releases) {
      JsonObject release = element.getAsJsonObject();
      stages.add(new Stage(new Release(release.get(VERSION).getAsString(), release.get(FORMAT).getAsInt(), family),
          release.getAsJsonObject(ITEMS)));
    }
  }

  /** Every release of {@code family}, oldest first. */
  public List<Release> releases(ItemLookFiles.Family family) {
    List<Release> releases = new ArrayList<>();
    for (Stage stage : stages) {
      if (stage.release().family() == family) {
        releases.add(stage.release());
      }
    }
    return releases;
  }

  /** The release of Minecraft {@code version}. */
  public Release release(String version) {
    for (Stage stage : stages) {
      if (stage.release().version().equals(version)) {
        return stage.release();
      }
    }
    throw new IllegalArgumentException("No vanilla items for Minecraft " + version);
  }

  /** The 26.x item definition of {@code item} in {@code release}, or null for an item that release does not have. */
  public JsonObject definition(String item, Release release) {
    JsonElement stored = stored(item, release, ItemLookFiles.Family.MODERN);
    if (stored == null) {
      return null;
    }
    if (stored.isJsonObject()) {
      return stored.getAsJsonObject().deepCopy();
    }
    JsonObject model = new JsonObject();
    model.addProperty("type", "minecraft:model");
    model.addProperty("model", "minecraft:" + (BLOCK.equals(stored.getAsString()) ? "block/" : "item/") + item);
    return wrap(model);
  }

  /** The 1.20.1/1.21.1 item model of {@code item} in {@code release}, or null for an item that release does not have. */
  public JsonObject model(String item, Release release) {
    JsonElement stored = stored(item, release, ItemLookFiles.Family.LEGACY);
    if (stored == null) {
      return null;
    }
    if (stored.isJsonObject()) {
      return stored.getAsJsonObject().deepCopy();
    }
    JsonObject model = new JsonObject();
    String kind = stored.getAsString();
    if (BLOCK.equals(kind)) {
      model.addProperty("parent", "minecraft:block/" + item);
      return model;
    }
    model.addProperty("parent", "minecraft:item/" + (HANDHELD.equals(kind) ? "handheld" : "generated"));
    JsonObject textures = new JsonObject();
    textures.addProperty("layer0", "minecraft:item/" + item);
    model.add("textures", textures);
    return model;
  }

  /** The newest file stored for {@code item} up to {@code release}, or null when that release has none. */
  private JsonElement stored(String item, Release release, ItemLookFiles.Family family) {
    if (release.family() != family) {
      throw new IllegalArgumentException("Minecraft " + release.version() + " reads " + release.family() + " item files");
    }
    JsonElement stored = null;
    for (Stage stage : stages) {
      if (stage.release().family() != family) {
        continue;
      }
      if (stage.items().has(item)) {
        stored = stage.items().get(item);
      }
      if (stage.release().equals(release)) {
        return stored == null || stored.isJsonNull() ? null : stored;
      }
    }
    throw new IllegalArgumentException("No vanilla items for Minecraft " + release.version());
  }

  /** How the snapshot stores the 26.x definition {@code definition} of {@code item}: one word or compact JSON. */
  public static String packDefinition(String item, JsonObject definition) {
    Objects.requireNonNull(item, "item");
    for (String kind : new String[] {ITEM, BLOCK}) {
      JsonObject model = new JsonObject();
      model.addProperty("type", "minecraft:model");
      model.addProperty("model", "minecraft:" + kind + "/" + item);
      if (definition.equals(wrap(model))) {
        return "\"" + kind + "\"";
      }
    }
    return COMPACT.toJson(definition);
  }

  /** How the snapshot stores the legacy item model {@code model} of {@code item}: one word or compact JSON. */
  public static String packModel(String item, JsonObject model) {
    Objects.requireNonNull(item, "item");
    JsonObject block = new JsonObject();
    block.addProperty("parent", "minecraft:block/" + item);
    if (model.equals(block)) {
      return "\"" + BLOCK + "\"";
    }
    for (String kind : new String[] {ITEM, HANDHELD}) {
      JsonObject flat = new JsonObject();
      flat.addProperty("parent", "minecraft:item/" + (HANDHELD.equals(kind) ? "handheld" : "generated"));
      JsonObject textures = new JsonObject();
      textures.addProperty("layer0", "minecraft:item/" + item);
      flat.add("textures", textures);
      if (model.equals(flat)) {
        return "\"" + kind + "\"";
      }
    }
    return COMPACT.toJson(model);
  }

  private static JsonObject wrap(JsonObject model) {
    JsonObject definition = new JsonObject();
    definition.add("model", model);
    return definition;
  }
}
