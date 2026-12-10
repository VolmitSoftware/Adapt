package art.arcane.adapt.util.common.misc;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptEnvironment;
import art.arcane.adapt.AdaptLog;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.item.MaterialNames;
import art.arcane.adapt.platform.EngineFeature;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.io.Json;
import art.arcane.adapt.util.common.scheduling.Tasks;
import art.arcane.adapt.util.config.ConfigFileSupport;
import art.arcane.adapt.util.config.ConfigHotload;
import art.arcane.adapt.util.config.TomlCodec;
import art.arcane.volmlib.util.collection.KMap;
import art.arcane.volmlib.util.hotload.ConfigHotloadEngine;
import art.arcane.volmlib.util.io.IO;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public record CustomModel(Id material, int model, Id modelKey, String headTexture) {
  public static final Id EMPTY_KEY = Id.minecraft("empty");
  private static final Map<String, URL> SKIN_URLS = new ConcurrentHashMap<>();
  private static final AtomicLong GENERATION = new AtomicLong();
  private static final AtomicBoolean ITEM_MODEL_WARNED = new AtomicBoolean();
  private static volatile UpdateChecker updateChecker = null;

  public CustomModel {
    if (headTexture != null && !headTexture.isBlank()) {
      try {
        skinUrl(headTexture);
      } catch (IOException error) {
        AdaptLog.warn("Invalid player head texture: " + error.getMessage());
        headTexture = null;
      }
    }
  }

  private static UpdateChecker checker() {
    UpdateChecker current = updateChecker;
    if (current == null) {
      synchronized (CustomModel.class) {
        current = updateChecker;
        if (current == null) {
          current = new UpdateChecker();
          current.load(false);
          updateChecker = current;
        }
      }
    }

    return current;
  }

  public static CustomModel get(Id fallback, String... path) {
    if (!AdaptConfig.get().isCustomModels())
      return new CustomModel(fallback, 0, null, null);

    return checker().get(fallback, path);
  }

  public static long generation() {
    return GENERATION.get();
  }

  public static void clear() {
    updateChecker = null;
    GENERATION.incrementAndGet();
  }

  /** Reads models.toml again; false when it could not be read, which is already logged. */
  public static boolean reloadFromDisk() {
    return reload(false);
  }

  /** As {@link #reloadFromDisk()}, but a missing file keeps the loaded icons instead of creating the file. */
  public static boolean reloadFromDiskPassive() {
    return reload(true);
  }

  private static boolean reload(boolean passive) {
    try {
      synchronized (CustomModel.class) {
        UpdateChecker current = updateChecker;
        if (current == null) {
          current = new UpdateChecker();
          updateChecker = current;
        }
        return current.load(passive);
      }
    } finally {
      GENERATION.incrementAndGet();
    }
  }

  public static boolean reloadSnapshot(String raw) {
    try {
      synchronized (CustomModel.class) {
        UpdateChecker current = updateChecker;
        if (current == null) {
          current = new UpdateChecker();
          updateChecker = current;
        }
        return current.reloadSnapshot(raw);
      }
    } finally {
      GENERATION.incrementAndGet();
    }
  }

  public ItemRef toItemStack() {
    return toItemStack(AdaptCore.platform().host().items().create(material));
  }

  public ItemRef toItemStack(ItemRef itemStack) {
    if (itemStack == null || itemStack.isEmpty()) {
      return itemStack;
    }

    CustomModelPort port = AdaptPorts.get(CustomModelPort.class, CustomModelPort.NONE);
    if (modelKey != null && !EMPTY_KEY.equals(modelKey) && itemModels()) {
      itemStack.setItemModel(modelKey);
    } else if (model != 0) {
      port.setCustomModelData(itemStack, model);
    }
    if (headTexture != null && !headTexture.isBlank()) {
      URL skin = SKIN_URLS.get(headTexture);
      if (skin != null) {
        port.setHeadTexture(itemStack, headTexture, skin);
      }
    }

    // Menu tiles are decoration, so vanilla component tooltips (bee counts, potion effects,
    // shulker contents) must never bleed into the adaptation lore.
    port.hideAdditionalTooltip(itemStack);
    return itemStack;
  }

  /**
   * True when the server can set an item model per stack. Before 1.21.2 a {@code modelKey} is ignored, the entry's
   * {@code model} number (custom model data) is used instead, and this is logged once.
   */
  private static boolean itemModels() {
    if (AdaptCore.platform().host().supports(EngineFeature.ITEM_MODEL)) {
      return true;
    }
    if (ITEM_MODEL_WARNED.compareAndSet(false, true)) {
      AdaptLog.warn("Item model keys in models.toml need Minecraft 1.21.2+; using the custom model data number instead.");
    }
    return false;
  }

  /**
   * Reads a {@code material} config value as Bukkit {@code Material.valueOf} did: exactly a constant name such as
   * {@code DIAMOND_SWORD}, or the full id of a modded item.
   */
  static Id parseMaterial(String raw) {
    Id material = MaterialNames.exact(raw);
    if (material == null) {
      material = MaterialNames.modded(raw);
    }
    if (material == null || material.isAir() || !isItem(material)) {
      throw new IllegalArgumentException("'" + raw + "' is not an item on this server");
    }
    return material;
  }

  /** The {@code material} config value for an id: the legacy constant name for vanilla ids, the full id otherwise. */
  static String materialName(Id material) {
    return material.isMinecraft() ? material.legacyName() : material.toString();
  }

  private static boolean isItem(Id material) {
    AdaptCore core = AdaptCore.current();
    if (core == null) {
      return true;
    }
    ItemOps items = core.getPlatform().host().items();
    return items.isItem(material);
  }

  private static URL skinUrl(String texture) throws IOException {
    URL cached = SKIN_URLS.get(texture);
    if (cached != null) {
      return cached;
    }
    try {
      String decoded = new String(Base64.getDecoder().decode(texture), StandardCharsets.UTF_8);
      JsonObject skin = Json.fromJson(decoded, JsonObject.class)
          .getAsJsonObject("textures").getAsJsonObject("SKIN");
      URI uri = URI.create(skin.get("url").getAsString());
      if (!("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()))
          || !"textures.minecraft.net".equals(uri.getHost()) || uri.getUserInfo() != null) {
        throw new IllegalArgumentException("Skin URL must use textures.minecraft.net");
      }
      URL url = uri.toURL();
      SKIN_URLS.put(texture, url);
      return url;
    } catch (RuntimeException error) {
      throw new IOException("Expected a base64 Minecraft skin texture", error);
    }
  }

  private static class UpdateChecker {
    private final Object lock = new Object();
    private final AtomicBoolean writeQueued = new AtomicBoolean(false);
    private final File modelsFile;
    private final KMap<String, CustomModel> cache = new KMap<>();
    private JsonObject json = new JsonObject();
    /** False while the file on disk could not be parsed: the in-memory entries then never replace it. */
    private boolean writable = true;
    /** What the file held when the entries were last read from it or written to it; null before either. */
    private String synced;

    private UpdateChecker() {
      modelsFile = AdaptEnvironment.dataFile("models.toml");
    }

    /**
     * Loads models.toml. An unreadable file is left as it is and the built-in icons are used in memory; a bad entry
     * is reported and skipped while every other entry loads.
     */
    public boolean load(boolean passive) {
      synchronized (lock) {
        cache.clear();
        if (!modelsFile.exists()) {
          if (passive) {
            AdaptLog.warn("models.toml is missing; keeping the icons already loaded.");
            return false;
          }
          json = new JsonObject();
          writable = true;
          scheduleWrite();
          ConfigFileSupport.recordMissingConfigCreated();
          return true;
        }

        try {
          String raw = IO.readAll(modelsFile);
          json = parseModels(raw);
          synced = raw;
          writable = true;
          return true;
        } catch (IOException error) {
          json = new JsonObject();
          writable = false;
          AdaptLog.warn("models.toml could not be read (" + error.getMessage()
              + "); using built-in icons and leaving the file unchanged.");
          return false;
        }
      }
    }

    public boolean reloadSnapshot(String raw) {
      synchronized (lock) {
        try {
          json = parseModels(raw);
          synced = raw;
          writable = true;
          cache.clear();
          return true;
        } catch (IOException error) {
          writable = false;
          AdaptLog.warn("models.toml could not be read (" + error.getMessage()
              + "); keeping the icons already loaded and leaving the file unchanged.");
          return false;
        }
      }
    }

    public CustomModel get(Id fallback, String... path) {
      String key = String.join("", path);
      CustomModel cached = cache.get(key);
      if (cached != null) {
        return cached;
      }

      CustomModel resolved = resolve(fallback, path);
      CustomModel raced = cache.putIfAbsent(key, resolved);
      return raced != null ? raced : resolved;
    }

    private CustomModel resolve(Id fallback, String... path) {
      synchronized (lock) {
        JsonObject node = this.json;
        for (String s : path) {
          if (!node.has(s)) {
            return set(new CustomModel(fallback, 0, EMPTY_KEY, null), path);
          }

          JsonElement v = node.get(s);
          if (!v.isJsonObject()) {
            AdaptLog.warn("Invalid json at path: " + String.join(".", path));
            return new CustomModel(fallback, 0, EMPTY_KEY, null);
          }
          node = v.getAsJsonObject();
        }

        try {
          return parseEntry(node, fallback);
        } catch (IOException | RuntimeException error) {
          return new CustomModel(fallback, 0, EMPTY_KEY, null);
        }
      }
    }

    public CustomModel set(CustomModel data, String... path) {
      synchronized (lock) {
        JsonObject node = this.json;
        for (String s : path) {
          if (!node.has(s))
            node.add(s, new JsonObject());

          JsonElement v = node.get(s);
          if (!v.isJsonObject()) {
            v = new JsonObject();
            node.add(s, v);
          }
          node = v.getAsJsonObject();
        }

        node.addProperty("material", materialName(data.material));
        node.addProperty("model", data.model);
        node.addProperty("modelKey", (data.modelKey == null ? EMPTY_KEY : data.modelKey).toString());
        node.addProperty("headTexture", data.headTexture == null ? "" : data.headTexture);
        if (!writable) {
          return data;
        }
      }

      scheduleWrite();
      return data;
    }

    private void scheduleWrite() {
      if (!writeQueued.compareAndSet(false, true)) {
        return;
      }

      Tasks.a(() -> {
        writeQueued.set(false);
        try {
          writeFile();
        } catch (IOException e) {
          AdaptLog.error("Failed to write models.toml");
          AdaptLog.error(e);
        }
      });
    }

    private static JsonObject parseModels(String raw) throws IOException {
      JsonObject loaded = parseTable(raw);
      reportInvalidEntries(loaded, "");
      return loaded;
    }

    private static JsonObject parseTable(String raw) throws IOException {
      if (raw == null || raw.isBlank()) {
        return new JsonObject();
      }
      JsonElement parsed;
      try {
        parsed = TomlCodec.toJsonElement(raw);
      } catch (IOException error) {
        Throwable cause = error.getCause();
        throw new IOException(cause != null && cause.getMessage() != null ? cause.getMessage() : "not valid TOML", error);
      }
      if (parsed == null || !parsed.isJsonObject()) {
        throw new IOException("expected a table of entries");
      }
      return parsed.getAsJsonObject();
    }

    private static void reportInvalidEntries(JsonObject node, String path) {
      try {
        parseEntry(node, EMPTY_KEY);
      } catch (IOException | RuntimeException error) {
        String reason = error.getMessage() != null ? error.getMessage() : error.getClass().getSimpleName();
        AdaptLog.warn("Skipping models.toml entry " + path + ": " + reason);
      }
      for (Map.Entry<String, JsonElement> entry : node.entrySet()) {
        if (entry.getValue().isJsonObject()) {
          String child = path.isEmpty() ? entry.getKey() : path + "." + entry.getKey();
          reportInvalidEntries(entry.getValue().getAsJsonObject(), child);
        }
      }
    }

    private static CustomModel parseEntry(JsonObject node, Id fallback) throws IOException {
      Id material = node.has("material") ? parseMaterial(node.get("material").getAsString()) : fallback;
      int model = node.has("model") ? node.get("model").getAsInt() : 0;
      Id modelKey = EMPTY_KEY;
      if (node.has("modelKey")) {
        String rawKey = node.get("modelKey").getAsString();
        modelKey = Id.tryParse(rawKey);
        if (modelKey == null) {
          throw new IllegalArgumentException("invalid item model key '" + rawKey + "'");
        }
      }
      String texture = node.has("headTexture") ? node.get("headTexture").getAsString() : null;
      if (texture != null && !texture.isBlank()) {
        skinUrl(texture);
      }
      return new CustomModel(material, model, modelKey, texture);
    }

    public void writeFile() throws IOException {
      try {
        ConfigHotload.<Void>writeTracked(modelsFile, () -> new ConfigHotloadEngine.Written<Void>(writeSerialized(), null));
      } catch (IOException | RuntimeException error) {
        throw error;
      } catch (Exception error) {
        throw new IOException("Failed to write models.toml", error);
      }
    }

    /**
     * Writes the entries when the file is missing, or when it still parses and the entries were loaded from it.
     * Otherwise the file is left as it is; returns what the file then holds. A file edited since the entries were read
     * or written, and not loaded by the watcher yet, is loaded instead of overwritten; entries it lacks are added again
     * the next time they are asked for.
     */
    private String writeSerialized() throws IOException {
      synchronized (lock) {
        if (modelsFile.exists()) {
          String current = IO.readAll(modelsFile);
          if (!writable || !parses(current)) {
            writable = false;
            return current;
          }
          if (!ConfigFileSupport.normalize(current).equals(ConfigFileSupport.normalize(synced))) {
            json = parseModels(current);
            synced = current;
            cache.clear();
            GENERATION.incrementAndGet();
            return current;
          }
        }
        String toml = ConfigFileSupport.serializeJsonElementToToml(json);
        IO.writeAll(modelsFile, toml);
        synced = toml;
        writable = true;
        return toml;
      }
    }

    private static boolean parses(String raw) {
      try {
        parseTable(raw);
        return true;
      } catch (IOException error) {
        return false;
      }
    }
  }
}
