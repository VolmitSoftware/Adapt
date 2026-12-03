package art.arcane.adapt.pack.neighbor;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The resource packs other plugins on this server build, found on disk: for each of {@link #PLUGINS} the newest zip in
 * its data folder, at most {@link #DEPTH} folders down, that holds a {@code pack.mcmeta}, then every path the operator
 * listed, a zip or an unzipped pack folder. A pack is read for the vanilla item definitions it replaces and for the
 * text vertex shaders it replaces, in the pack itself and in its overlays.
 */
public final class NeighborPacks {
  /** Data folder names of the plugins whose packs are looked for. */
  public static final List<String> PLUGINS = List.of("ItemsAdder", "CraftEngine", "Nexo", "Oraxen");
  static final int DEPTH = 3;
  private static final String META = "pack.mcmeta";
  private static final String ITEMS = "assets/minecraft/items/";
  private static final String SHADERS = "assets/minecraft/shaders/core/";
  private static final String JSON = ".json";
  private static final String ZIP = ".zip";
  /** The text vertex shaders the Adapt pack replaces for its HUD corner. */
  private static final List<String> TEXT_SHADERS = List.of("rendertype_text.vsh", "rendertype_text_intensity.vsh", "text.vsh");

  private final Path plugins;
  private final Path own;
  private final Supplier<List<String>> listed;

  /**
   * Looks below {@code plugins}, the folder holding every plugin's data folder, skipping {@code own}, Adapt's;
   * {@code listed} are the operator's extra paths, read on every look.
   */
  public NeighborPacks(Path plugins, Path own, Supplier<List<String>> listed) {
    this.plugins = plugins;
    this.own = own == null ? null : own.toAbsolutePath().normalize();
    this.listed = Objects.requireNonNull(listed, "listed");
  }

  /** A pack file or folder as last seen on disk. */
  public record Candidate(String name, Path path, long size, long modified) {
  }

  /**
   * What one pack holds: its replaced vanilla item definitions by item name, its text vertex shaders by pack path, and
   * its {@code pack.mcmeta}, which names its overlays.
   */
  public record Contents(String name, Path path, Map<String, JsonObject> items, Map<String, String> shaders, JsonObject meta) {
    public Contents {
      items = Map.copyOf(items);
      shaders = Map.copyOf(shaders);
    }
  }

  /** Every candidate now on disk: per plugin its zips newest first, then the listed paths in order. */
  public List<Candidate> find() {
    List<Candidate> found = new ArrayList<>();
    if (plugins != null && Files.isDirectory(plugins)) {
      for (String plugin : PLUGINS) {
        found.addAll(zips(plugin, plugins.resolve(plugin)));
      }
    }
    for (String entry : listed.get()) {
      if (entry == null || entry.isBlank()) {
        continue;
      }
      Path path = Path.of(entry.trim());
      Candidate candidate = candidate(path.getFileName().toString(), path);
      if (candidate != null) {
        found.add(candidate);
      }
    }
    return found;
  }

  /** The first readable pack of each name in {@code candidates}, in their order. */
  public static List<Contents> read(List<Candidate> candidates) {
    List<Contents> packs = new ArrayList<>();
    List<String> done = new ArrayList<>();
    for (Candidate candidate : candidates) {
      if (done.contains(candidate.name())) {
        continue;
      }
      try {
        Contents contents = Files.isDirectory(candidate.path()) ? folder(candidate) : zip(candidate);
        if (contents != null) {
          packs.add(contents);
          done.add(candidate.name());
        }
      } catch (IOException | RuntimeException unreadable) {
        // A pack still being written, or not a pack: the next candidate of that name is tried.
      }
    }
    return packs;
  }

  private List<Candidate> zips(String plugin, Path folder) {
    if (!Files.isDirectory(folder)) {
      return List.of();
    }
    List<Candidate> zips = new ArrayList<>();
    try (Stream<Path> walk = Files.walk(folder, DEPTH)) {
      for (Path file : (Iterable<Path>) walk::iterator) {
        if (!file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(ZIP) || !Files.isRegularFile(file)
            || own != null && file.toAbsolutePath().normalize().startsWith(own)) {
          continue;
        }
        Candidate candidate = candidate(plugin, file);
        if (candidate != null) {
          zips.add(candidate);
        }
      }
    } catch (IOException | RuntimeException unreadable) {
      return List.of();
    }
    zips.sort(Comparator.comparingLong(Candidate::modified).reversed().thenComparing((Candidate zip) -> zip.path().toString()));
    return zips;
  }

  private static Candidate candidate(String name, Path path) {
    try {
      if (Files.isDirectory(path)) {
        Path meta = path.resolve(META);
        return Files.isRegularFile(meta) ? new Candidate(name, path, 0L, modified(path.resolve("assets"), meta)) : null;
      }
      return Files.isRegularFile(path) ? new Candidate(name, path, Files.size(path), Files.getLastModifiedTime(path).toMillis())
          : null;
    } catch (IOException unreadable) {
      return null;
    }
  }

  private static long modified(Path assets, Path meta) throws IOException {
    long newest = Files.getLastModifiedTime(meta).toMillis();
    Path items = assets.resolve("minecraft").resolve("items");
    if (Files.isDirectory(items)) {
      newest = Math.max(newest, Files.getLastModifiedTime(items).toMillis());
    }
    return newest;
  }

  private static Contents zip(Candidate candidate) throws IOException {
    try (ZipFile zip = new ZipFile(candidate.path().toFile())) {
      ZipEntry metaEntry = zip.getEntry(META);
      if (metaEntry == null) {
        return null;
      }
      JsonObject meta;
      try (InputStream in = zip.getInputStream(metaEntry)) {
        meta = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
      }
      Map<String, JsonObject> items = new TreeMap<>();
      Map<String, String> shaders = new TreeMap<>();
      Enumeration<? extends ZipEntry> entries = zip.entries();
      while (entries.hasMoreElements()) {
        ZipEntry entry = entries.nextElement();
        String name = entry.getName();
        if (entry.isDirectory()) {
          continue;
        }
        if (item(name) != null) {
          try (InputStream in = zip.getInputStream(entry)) {
            put(items, name, in.readAllBytes());
          }
        } else if (textShader(name)) {
          try (InputStream in = zip.getInputStream(entry)) {
            shaders.put(name, new String(in.readAllBytes(), StandardCharsets.UTF_8));
          }
        }
      }
      return new Contents(candidate.name(), candidate.path(), items, shaders, meta);
    }
  }

  private static Contents folder(Candidate candidate) throws IOException {
    Path root = candidate.path();
    Map<String, JsonObject> items = new TreeMap<>();
    Map<String, String> shaders = new TreeMap<>();
    List<Path> roots = new ArrayList<>(List.of(root));
    try (Stream<Path> children = Files.list(root)) {
      children.filter(Files::isDirectory).forEach(roots::add);
    }
    for (Path layer : roots) {
      String prefix = layer.equals(root) ? "" : layer.getFileName() + "/";
      Path folder = layer.resolve(ITEMS);
      if (Files.isDirectory(folder)) {
        try (Stream<Path> files = Files.list(folder)) {
          for (Path file : (Iterable<Path>) files::iterator) {
            String path = prefix + ITEMS + file.getFileName();
            if (item(path) != null && Files.isRegularFile(file)) {
              put(items, path, Files.readAllBytes(file));
            }
          }
        }
      }
      Path core = layer.resolve(SHADERS);
      if (!Files.isDirectory(core)) {
        continue;
      }
      try (Stream<Path> files = Files.list(core)) {
        for (Path file : (Iterable<Path>) files::iterator) {
          String path = prefix + SHADERS + file.getFileName();
          if (textShader(path) && Files.isRegularFile(file)) {
            shaders.put(path, Files.readString(file, StandardCharsets.UTF_8));
          }
        }
      }
    }
    JsonObject meta = JsonParser.parseString(Files.readString(root.resolve(META), StandardCharsets.UTF_8)).getAsJsonObject();
    return new Contents(candidate.name(), root, items, shaders, meta);
  }

  /**
   * The item a pack path defines, or null: {@code assets/minecraft/items/<item>.json}, not in a subfolder, in the pack
   * itself or in one of its overlays.
   */
  static String item(String path) {
    int at = path.indexOf(ITEMS);
    if (at < 0 || at > 0 && path.indexOf('/') != at - 1 || !path.endsWith(JSON)) {
      return null;
    }
    String item = path.substring(at + ITEMS.length(), path.length() - JSON.length());
    return item.isEmpty() || item.indexOf('/') >= 0 ? null : item;
  }

  /** Whether a pack path is a text vertex shader Adapt replaces too, in the pack itself or in one of its overlays. */
  private static boolean textShader(String path) {
    int at = path.indexOf(SHADERS);
    if (at < 0 || at > 0 && path.indexOf('/') != at - 1) {
      return false;
    }
    return TEXT_SHADERS.contains(path.substring(at + SHADERS.length()));
  }

  private static void put(Map<String, JsonObject> items, String path, byte[] bytes) {
    try {
      JsonElement parsed = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
      if (parsed.isJsonObject() && parsed.getAsJsonObject().has("model")) {
        items.put(path, parsed.getAsJsonObject());
      }
    } catch (JsonParseException malformed) {
      // A definition that does not parse cannot be kept; Adapt's own file stays as it is for that item.
    }
  }
}
