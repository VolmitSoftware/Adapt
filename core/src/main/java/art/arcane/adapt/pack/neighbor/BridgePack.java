package art.arcane.adapt.pack.neighbor;

import art.arcane.adapt.pack.link.PackArtifact;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * The pack that lets Adapt's pack and another plugin's replace the same vanilla file. The client reads only the top
 * pack's copy, so this pack goes on top of both with one copy that does both jobs. For a shared item definition,
 * Adapt's custom model data numbers pick Adapt's models and every other stack goes to the other pack's definition, in
 * the pack itself and again in each of Adapt's overlays that replaces that definition for newer clients. For a shared text vertex shader, the copy is the other pack's shader with Adapt's HUD corner move added (see
 * {@link ShaderJoin}), at the same path and in the same overlay. With nothing shared there is no pack.
 */
public final class BridgePack {
  private static final Gson PRETTY = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();
  private static final String ITEMS = "assets/minecraft/items/";
  private static final String JSON = ".json";
  private static final String META = "pack.mcmeta";
  private static final String DESCRIPTION = "Adapt next to other packs";
  private static final String SHADERS = "assets/minecraft/shaders/core/";
  private static final String VERTEX = ".vsh";
  private static final String DISPATCH = "minecraft:range_dispatch";
  /** Zip entries carry one fixed time so the same files always give the same pack hash. */
  private static final long ENTRY_TIME = 315_532_800_000L;

  private BridgePack() {
  }

  /** One shared item: whose definition Adapt's was joined with, and whether that one uses numbers Adapt uses too. */
  public record Shared(String item, String neighbor, boolean numbersOverlap) {
  }

  /**
   * The pack, or null when nothing is shared; every shared item in item order; the neighbours whose text shader was
   * joined with Adapt's, and those whose shader could not be.
   */
  public record Built(PackArtifact artifact, List<Shared> shared, List<String> shaders, List<String> unjoined) {
    public Built {
      shared = List.copyOf(shared);
      shaders = List.copyOf(shaders);
      unjoined = List.copyOf(unjoined);
    }
  }

  /**
   * What a bridge needs from the Adapt pack: its replaced item definitions by item name, the same for each overlay that
   * replaces some (in {@code pack.mcmeta} order), its {@code pack.mcmeta} and the pack formats it names, and the HUD
   * corner function of its text shader, or null when the pack has no such shader.
   */
  public record Own(Map<String, JsonObject> items, List<Overlay> overlays, JsonObject meta, String hudCorner, int minFormat, int maxFormat) {
  }

  /** An overlay of the Adapt pack holding item definitions: its folder, the first pack format it applies to, its definitions. */
  public record Overlay(String directory, int minFormat, Map<String, JsonObject> items) {
  }

  /** Reads what a bridge over {@code pack} needs from it. */
  public static Own own(PackArtifact pack) throws IOException {
    Map<String, Map<String, JsonObject>> folders = new TreeMap<>();
    JsonObject meta = null;
    String hudCorner = null;
    try (ZipInputStream in = new ZipInputStream(pack.open())) {
      ZipEntry entry;
      while ((entry = in.getNextEntry()) != null) {
        String name = entry.getName();
        int at = name.indexOf(ITEMS);
        if (name.equals(META)) {
          meta = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        } else if (hudCorner == null && name.endsWith(VERTEX) && name.contains(SHADERS)) {
          hudCorner = ShaderJoin.function(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } else if (at >= 0 && name.endsWith(JSON) && name.indexOf('/', at + ITEMS.length()) < 0
            && (at == 0 || name.lastIndexOf('/', at - 2) < 0)) {
          folders.computeIfAbsent(at == 0 ? "" : name.substring(0, at - 1), (String folder) -> new TreeMap<>())
              .put(name.substring(at + ITEMS.length(), name.length() - JSON.length()),
                  JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject());
        }
      }
    }
    if (meta == null) {
      throw new IOException("the Adapt pack has no " + META);
    }
    List<Overlay> overlays = new ArrayList<>();
    JsonElement listed = meta.get("overlays");
    if (listed != null && listed.isJsonObject() && listed.getAsJsonObject().has("entries")) {
      for (JsonElement element : listed.getAsJsonObject().getAsJsonArray("entries")) {
        JsonObject overlay = element.getAsJsonObject();
        Map<String, JsonObject> items = folders.get(overlay.get("directory").getAsString());
        int[] range = range(overlay);
        if (items != null && range != null) {
          overlays.add(new Overlay(overlay.get("directory").getAsString(), range[0], items));
        }
      }
    }
    JsonObject formats = meta.getAsJsonObject("pack");
    return new Own(folders.getOrDefault("", Map.of()), overlays, meta, hudCorner, first(formats.get("min_format")),
        first(formats.get("max_format")));
  }

  /** Joins {@code own} with {@code neighbors}; where two neighbours replace the same item the first one is kept. */
  public static Built build(Own own, List<NeighborPacks.Contents> neighbors) {
    TreeMap<String, byte[]> files = new TreeMap<>();
    Map<String, Shared> shared = new TreeMap<>();
    List<String> shaders = new ArrayList<>();
    List<String> unjoined = new ArrayList<>();
    JsonArray overlays = new JsonArray();
    Set<String> folders = new HashSet<>();
    for (NeighborPacks.Contents neighbor : neighbors) {
      Map<String, byte[]> theirs = new TreeMap<>();
      for (Map.Entry<String, JsonObject> entry : neighbor.items().entrySet()) {
        String item = NeighborPacks.item(entry.getKey());
        JsonObject ours = own.items().get(item);
        Shared earlier = shared.get(item);
        if (ours == null || earlier != null && !earlier.neighbor().equals(neighbor.name())) {
          continue;
        }
        JsonObject joined = join(ours, entry.getValue());
        if (joined != null) {
          theirs.put(entry.getKey(), (PRETTY.toJson(joined) + "\n").getBytes(StandardCharsets.UTF_8));
          shared.put(item, new Shared(item, neighbor.name(),
              earlier != null && earlier.numbersOverlap() || overlap(ours, entry.getValue())));
          if (entry.getKey().startsWith(ITEMS)) {
            ownOverlays(own, item, entry, files, overlays, folders);
          }
        }
      }
      if (!neighbor.shaders().isEmpty() && own.hudCorner() != null) {
        Map<String, byte[]> joined = shaders.isEmpty() ? shaders(neighbor, own.hudCorner()) : null;
        if (joined == null) {
          unjoined.add(neighbor.name());
        } else {
          theirs.putAll(joined);
          shaders.add(neighbor.name());
        }
      }
      for (JsonElement overlay : overlays(neighbor, theirs, own.minFormat(), own.maxFormat())) {
        if (folders.add(overlay.getAsJsonObject().get("directory").getAsString())) {
          overlays.add(overlay);
        }
      }
      theirs.forEach(files::putIfAbsent);
    }
    shared.keySet().removeIf((String item) -> files.keySet().stream().noneMatch((String path) -> item.equals(NeighborPacks.item(path))));
    if (files.isEmpty()) {
      return new Built(null, List.copyOf(shared.values()), shaders, unjoined);
    }
    files.put(META, (PRETTY.toJson(meta(own.meta(), overlays)) + "\n").getBytes(StandardCharsets.UTF_8));
    return new Built(PackArtifact.of(zip(files)), List.copyOf(shared.values()), shaders, unjoined);
  }

  /**
   * Joins {@code entry}, a neighbour's definition of {@code item} outside its overlays, with Adapt's definition in each
   * overlay of Adapt's that replaces it, into {@code files} at that overlay's folder, listing the overlay once.
   */
  private static void ownOverlays(Own own, String item, Map.Entry<String, JsonObject> entry, Map<String, byte[]> files, JsonArray overlays,
                                  Set<String> folders) {
    for (Overlay overlay : own.overlays()) {
      JsonObject ours = overlay.items().get(item);
      JsonObject joined = ours == null ? null : join(ours, entry.getValue());
      if (joined == null) {
        continue;
      }
      files.putIfAbsent(overlay.directory() + "/" + entry.getKey(), (PRETTY.toJson(joined) + "\n").getBytes(StandardCharsets.UTF_8));
      if (folders.add(overlay.directory())) {
        JsonObject listed = new JsonObject();
        listed.addProperty("directory", overlay.directory());
        listed.addProperty("min_format", Math.max(own.minFormat(), overlay.minFormat()));
        listed.addProperty("max_format", own.maxFormat());
        overlays.add(listed);
      }
    }
  }

  /** Every text shader of {@code neighbor} with the HUD corner added, by pack path, or null when one cannot take it. */
  private static Map<String, byte[]> shaders(NeighborPacks.Contents neighbor, String hudCorner) {
    Map<String, byte[]> joined = new TreeMap<>();
    for (Map.Entry<String, String> shader : neighbor.shaders().entrySet()) {
      String source = ShaderJoin.join(shader.getValue(), hudCorner);
      if (source == null) {
        return null;
      }
      joined.put(shader.getKey(), source.getBytes(StandardCharsets.UTF_8));
    }
    return joined;
  }

  /**
   * The overlays of {@code neighbor} that hold one of {@code files} and apply to a pack format between {@code min} and
   * {@code max}, cut to that range. Files in every other overlay are taken out of {@code files}: no client the Adapt
   * pack reaches reads them.
   */
  private static JsonArray overlays(NeighborPacks.Contents neighbor, Map<String, byte[]> files, int min, int max) {
    JsonArray kept = new JsonArray();
    Set<String> folders = new HashSet<>();
    JsonElement overlays = neighbor.meta().get("overlays");
    if (overlays != null && overlays.isJsonObject() && overlays.getAsJsonObject().has("entries")) {
      for (JsonElement element : overlays.getAsJsonObject().getAsJsonArray("entries")) {
        JsonObject entry = element.getAsJsonObject();
        String folder = entry.get("directory").getAsString() + "/";
        int[] range = range(entry);
        if (range == null || range[0] > max || range[1] < min
            || files.keySet().stream().noneMatch((String path) -> path.startsWith(folder))) {
          continue;
        }
        JsonObject cut = new JsonObject();
        cut.addProperty("directory", entry.get("directory").getAsString());
        cut.addProperty("min_format", Math.max(min, range[0]));
        cut.addProperty("max_format", Math.min(max, range[1]));
        kept.add(cut);
        folders.add(folder);
      }
    }
    files.keySet().removeIf((String path) -> !path.startsWith("assets/") && folders.stream().noneMatch(path::startsWith));
    return kept;
  }

  /** The pack formats an overlay entry applies to, as it names them in either spelling, or null when it names none. */
  private static int[] range(JsonObject entry) {
    if (entry.has("min_format") && entry.has("max_format")) {
      return new int[] {first(entry.get("min_format")), first(entry.get("max_format"))};
    }
    JsonElement formats = entry.get("formats");
    if (formats == null) {
      return null;
    }
    if (formats.isJsonObject()) {
      JsonObject span = formats.getAsJsonObject();
      return new int[] {span.get("min_inclusive").getAsInt(), span.get("max_inclusive").getAsInt()};
    }
    if (formats.isJsonArray()) {
      return new int[] {formats.getAsJsonArray().get(0).getAsInt(), formats.getAsJsonArray().get(1).getAsInt()};
    }
    return new int[] {formats.getAsInt(), formats.getAsInt()};
  }

  /** A pack format written as a number or as a major and minor pair. */
  private static int first(JsonElement format) {
    return format.isJsonArray() ? format.getAsJsonArray().get(0).getAsInt() : format.getAsInt();
  }

  /**
   * Adapt's definition {@code ours} with every stack it leaves to vanilla handed to {@code theirs} instead, or null
   * when {@code ours} is not a dispatch on Adapt's numbers or {@code theirs} already holds Adapt's models, as the
   * definition of a pack Adapt's own was merged into does.
   */
  static JsonObject join(JsonObject ours, JsonObject theirs) {
    JsonElement root = ours.get("model");
    if (root == null || !root.isJsonObject() || !theirs.has("model")) {
      return null;
    }
    JsonObject dispatch = root.getAsJsonObject();
    if (!dispatch.has("type") || !DISPATCH.equals(dispatch.get("type").getAsString()) || !dispatch.has("fallback")
        || !dispatch.has("entries")) {
      return null;
    }
    JsonElement vanilla = dispatch.get("fallback");
    String theirText = theirs.toString();
    JsonObject joinedDispatch = dispatch.deepCopy();
    JsonElement base = theirs.get("model");
    for (JsonElement element : joinedDispatch.getAsJsonArray("entries")) {
      JsonObject entry = element.getAsJsonObject();
      JsonElement model = entry.get("model");
      if (vanilla.equals(model)) {
        entry.add("model", base.deepCopy());
      } else if (theirText.contains(model.toString())) {
        return null;
      }
    }
    joinedDispatch.add("fallback", base.deepCopy());
    JsonObject joined = theirs.deepCopy();
    joined.add("model", joinedDispatch);
    return joined;
  }

  /** Whether {@code theirs} switches on a custom model data number that is one of Adapt's in {@code ours}. */
  static boolean overlap(JsonObject ours, JsonObject theirs) {
    JsonObject dispatch = ours.getAsJsonObject("model");
    JsonElement vanilla = dispatch.get("fallback");
    Set<Double> numbers = new HashSet<>();
    for (JsonElement element : dispatch.getAsJsonArray("entries")) {
      JsonObject entry = element.getAsJsonObject();
      if (!vanilla.equals(entry.get("model"))) {
        numbers.add(entry.get("threshold").getAsDouble());
      }
    }
    return thresholds(theirs.get("model"), numbers);
  }

  private static boolean thresholds(JsonElement node, Set<Double> numbers) {
    if (node == null) {
      return false;
    }
    if (node.isJsonArray()) {
      for (JsonElement child : node.getAsJsonArray()) {
        if (thresholds(child, numbers)) {
          return true;
        }
      }
      return false;
    }
    if (!node.isJsonObject()) {
      return false;
    }
    JsonObject object = node.getAsJsonObject();
    JsonElement threshold = object.get("threshold");
    if (threshold != null && threshold.isJsonPrimitive() && threshold.getAsJsonPrimitive().isNumber()
        && numbers.contains(threshold.getAsDouble())) {
      return true;
    }
    for (Map.Entry<String, JsonElement> child : object.entrySet()) {
      if (thresholds(child.getValue(), numbers)) {
        return true;
      }
    }
    return false;
  }

  /** The Adapt pack's {@code pack.mcmeta} with the bridge's description and {@code overlays} in place of its own. */
  private static JsonObject meta(JsonObject source, JsonArray overlays) {
    JsonObject pack = source.getAsJsonObject("pack").deepCopy();
    pack.addProperty("description", DESCRIPTION);
    JsonObject meta = new JsonObject();
    meta.add("pack", pack);
    if (!overlays.isEmpty()) {
      JsonObject entries = new JsonObject();
      entries.add("entries", overlays);
      meta.add("overlays", entries);
    }
    return meta;
  }

  private static byte[] zip(TreeMap<String, byte[]> files) {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ZipOutputStream out = new ZipOutputStream(bytes)) {
      for (Map.Entry<String, byte[]> file : files.entrySet()) {
        ZipEntry entry = new ZipEntry(file.getKey());
        entry.setTime(ENTRY_TIME);
        out.putNextEntry(entry);
        out.write(file.getValue());
        out.closeEntry();
      }
    } catch (IOException impossible) {
      throw new IllegalStateException("could not zip the bridge pack", impossible);
    }
    return bytes.toByteArray();
  }
}
