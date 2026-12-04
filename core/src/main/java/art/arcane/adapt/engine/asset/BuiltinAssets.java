package art.arcane.adapt.engine.asset;

import art.arcane.adapt.api.asset.AssetBundle;
import art.arcane.adapt.api.asset.AssetEntry;
import art.arcane.adapt.platform.value.Id;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemNotFoundException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Adapt's own art as the {@code adapt} bundle. The build writes {@value #INDEX} next to the files, one path below
 * {@code assets/adapt/} per line, because a packed or directory-stripped jar cannot be listed. Images the build packed
 * into {@link AssetPixels#BUILTIN} read as PNGs encoded from those pixels.
 *
 * <p>Every file is read in one pass from the jar or folder that holds the first listed file. A class loader lookup per
 * file would search every jar the loader knows, which on a large mod pack costs seconds; a file the pass does not
 * find is still looked up through the loader. {@link #preload} reads the bundle on a worker thread while the server
 * is still loading, and {@link #take} hands it to the core start, waiting for the worker when it is not done yet.
 */
public final class BuiltinAssets {
  public static final String INDEX = "assets/adapt/asset-index.txt";
  private static final String ROOT = "assets/" + Id.ADAPT + "/";
  private static final AtomicReference<Preload> PRELOAD = new AtomicReference<>();

  private record Preload(ClassLoader loader, CompletableFuture<AssetBundle> bundle) {
  }

  private BuiltinAssets() {
  }

  /** Starts reading the bundle of {@code loader} on a worker thread; does nothing while an earlier one is untaken. */
  public static void preload(ClassLoader loader) {
    Objects.requireNonNull(loader, "loader");
    Preload preload = new Preload(loader, new CompletableFuture<>());
    if (!PRELOAD.compareAndSet(null, preload)) {
      return;
    }
    Thread worker = new Thread(() -> {
      try {
        preload.bundle().complete(bundle(loader));
      } catch (Throwable failure) {
        preload.bundle().completeExceptionally(failure);
      }
    }, "Adapt asset preload");
    worker.setDaemon(true);
    worker.start();
  }

  /**
   * The bundle {@link #preload} started for {@code loader}, once its worker is done, or the bundle read on this thread
   * when none was started for it. Each preload is taken once.
   */
  public static AssetBundle take(ClassLoader loader) {
    Preload preload = PRELOAD.getAndSet(null);
    if (preload == null || preload.loader() != loader) {
      return bundle(loader);
    }
    try {
      return preload.bundle().join();
    } catch (CompletionException failure) {
      if (failure.getCause() instanceof RuntimeException runtime) {
        throw runtime;
      }
      if (failure.getCause() instanceof Error error) {
        throw error;
      }
      throw failure;
    }
  }

  /** The bundle {@code loader} holds, with every file already read; empty when the index is missing. */
  public static AssetBundle bundle(ClassLoader loader) {
    Objects.requireNonNull(loader, "loader");
    URL index = loader.getResource(INDEX);
    List<String> paths = index == null ? List.of() : paths(index);
    Map<String, byte[]> contents = new HashMap<>();
    for (Map.Entry<String, AssetPixels.Image> image : AssetPixels.builtin(loader).entrySet()) {
      contents.put(image.getKey(), AssetPixels.png(image.getValue()));
    }
    List<String> files = paths.stream().filter((String path) -> !contents.containsKey(path)).toList();
    if (!files.isEmpty()) {
      contents.putAll(readTogether(loader, files));
    }
    List<AssetEntry> entries = new ArrayList<>(paths.size());
    for (String path : paths) {
      entries.add(AssetBundle.classify(Id.ADAPT, path));
    }
    List<AssetEntry> listed = List.copyOf(entries);
    return new AssetBundle() {
      @Override
      public String namespace() {
        return Id.ADAPT;
      }

      @Override
      public List<AssetEntry> entries() {
        return listed;
      }

      @Override
      public byte[] read(AssetEntry entry) {
        byte[] bytes = contents.get(entry.path());
        return bytes != null ? bytes : readThroughLoader(loader, entry.path());
      }
    };
  }

  private static List<String> paths(URL index) {
    List<String> paths = new ArrayList<>();
    try (InputStream stream = index.openStream();
         BufferedReader lines = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
      for (String line = lines.readLine(); line != null; line = lines.readLine()) {
        String path = line.strip();
        if (!path.isEmpty()) {
          paths.add(path);
        }
      }
    } catch (IOException failure) {
      throw new UncheckedIOException("Cannot read " + INDEX, failure);
    }
    return paths;
  }

  /** Every listed file found beside the first one, by path; empty when its location cannot be opened directly. */
  private static Map<String, byte[]> readTogether(ClassLoader loader, List<String> paths) {
    String first = ROOT + paths.get(0);
    URL located = loader.getResource(first);
    if (located == null) {
      return Map.of();
    }
    if ("jar".equals(located.getProtocol())) {
      Path jar = jarFile(located);
      return jar == null ? Map.of() : readJar(jar, paths);
    }
    Path root = folder(located, first);
    return root == null ? Map.of() : readFolder(root, paths);
  }

  /** The jar file of a {@code jar:file:/...!/entry} URL; null for a jar nested in another. */
  private static Path jarFile(URL url) {
    String spec = url.toString();
    int separator = spec.indexOf("!/");
    if (separator < 0 || spec.indexOf("!/", separator + 2) >= 0) {
      return null;
    }
    try {
      URI inner = new URI(spec.substring("jar:".length(), separator));
      return "file".equals(inner.getScheme()) ? Path.of(inner) : null;
    } catch (URISyntaxException | IllegalArgumentException failure) {
      return null;
    }
  }

  /** The folder {@code relative} sits in below {@code url}, in whatever file system the URL names; null if none is open. */
  private static Path folder(URL url, String relative) {
    try {
      Path file = Path.of(url.toURI());
      Path root = file;
      for (int segment = 0; segment < relative.split("/").length && root != null; segment++) {
        root = root.getParent();
      }
      return root;
    } catch (URISyntaxException | IllegalArgumentException | FileSystemNotFoundException | SecurityException failure) {
      return null;
    }
  }

  private static Map<String, byte[]> readJar(Path jar, List<String> paths) {
    Map<String, byte[]> contents = new HashMap<>();
    try (ZipFile zip = new ZipFile(jar.toFile())) {
      for (String path : paths) {
        ZipEntry entry = zip.getEntry(ROOT + path);
        if (entry != null && !entry.isDirectory()) {
          try (InputStream stream = zip.getInputStream(entry)) {
            contents.put(path, stream.readAllBytes());
          }
        }
      }
    } catch (IOException failure) {
      return Map.of();
    }
    return contents;
  }

  private static Map<String, byte[]> readFolder(Path root, List<String> paths) {
    Map<String, byte[]> contents = new HashMap<>();
    for (String path : paths) {
      Path file = root.resolve(ROOT + path);
      try {
        if (Files.isRegularFile(file)) {
          contents.put(path, Files.readAllBytes(file));
        }
      } catch (IOException failure) {
        // Left out here, so the read goes through the class loader and reports its own failure.
      }
    }
    return contents;
  }

  private static byte[] readThroughLoader(ClassLoader loader, String path) {
    try (InputStream stream = loader.getResourceAsStream(ROOT + path)) {
      if (stream == null) {
        throw new IllegalArgumentException("Listed but missing: " + ROOT + path);
      }
      return stream.readAllBytes();
    } catch (IOException failure) {
      throw new UncheckedIOException("Cannot read " + ROOT + path, failure);
    }
  }
}
