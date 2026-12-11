package art.arcane.adapt.engine.item.look;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Vanilla's own art for every item, which a generated item look falls back to: the 26.x item definitions and the
 * 1.20.1/1.21.1 item models, read from {@value #RESOURCE} (written by the pack project's {@code vanillaItems} task). A
 * file that only names its own texture or block model is stored as one word: {@code item}, {@code handheld} or
 * {@code block}.
 */
public final class VanillaItems {
  public static final String RESOURCE = "art/arcane/adapt/engine/item/look/vanilla-items.json";
  public static final String LEGACY = "legacy";
  public static final String MODERN = "modern";
  public static final String VARIES = "varies";
  private static final Gson COMPACT = new GsonBuilder().disableHtmlEscaping().create();
  private static final String ITEM = "item";
  private static final String HANDHELD = "handheld";
  private static final String BLOCK = "block";
  private static volatile VanillaItems builtin;

  private final JsonObject legacy;
  private final JsonObject modern;
  private final Set<String> varies;

  private VanillaItems(JsonObject legacy, JsonObject modern, Set<String> varies) {
    this.legacy = legacy;
    this.modern = modern;
    this.varies = varies;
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
    Set<String> varies = new HashSet<>();
    for (JsonElement item : root.getAsJsonArray(VARIES)) {
      varies.add(item.getAsString());
    }
    return new VanillaItems(root.getAsJsonObject(LEGACY), root.getAsJsonObject(MODERN), Set.copyOf(varies));
  }

  /**
   * Whether the clients of one family ship different art for {@code item}. Only the oldest client's file is stored,
   * and a newer client may not be able to read it (26.2 dropped the {@code bed} special model, 26.3 the
   * {@code map_color} tint), so no look may fall back to it.
   */
  public boolean varies(String item) {
    return varies.contains(item);
  }

  /** The 26.x item definition of {@code item}, or null for an item 26.x does not have. */
  public JsonObject definition(String item) {
    JsonElement stored = modern.get(item);
    if (stored == null) {
      return null;
    }
    if (stored.isJsonObject()) {
      return stored.getAsJsonObject().deepCopy();
    }
    JsonObject model = new JsonObject();
    model.addProperty("type", "minecraft:model");
    model.addProperty("model", "minecraft:" + (BLOCK.equals(stored.getAsString()) ? "block/" : "item/") + item);
    JsonObject definition = new JsonObject();
    definition.add("model", model);
    return definition;
  }

  /** The 1.20.1/1.21.1 item model of {@code item}, or null for an item those versions do not have. */
  public JsonObject model(String item) {
    JsonElement stored = legacy.get(item);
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
