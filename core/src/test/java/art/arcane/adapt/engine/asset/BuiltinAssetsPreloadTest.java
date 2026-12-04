package art.arcane.adapt.engine.asset;

import art.arcane.adapt.api.asset.AssetBundle;
import art.arcane.adapt.api.asset.AssetEntry;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The built-in art read on a worker thread reaches the catalog whole: the core start waits for the worker, and the
 * catalog shows nothing until every file is installed at once.
 */
class BuiltinAssetsPreloadTest {
  private static final List<String> FILES = List.of("textures/gui/skill/agility.png", "textures/gui/skill/axes.png",
      "textures/gui/skill/rift.png");

  @TempDir
  Path root;

  @AfterEach
  void takeAnyLeftover() throws IOException {
    try (URLClassLoader empty = new URLClassLoader(new URL[0], null)) {
      BuiltinAssets.take(empty);
    }
  }

  @Test
  void theStartWaitsForTheWorkerAndGetsEveryFile() throws Exception {
    writeArt();
    CountDownLatch release = new CountDownLatch(1);
    try (GatedLoader loader = new GatedLoader(root, release)) {
      BuiltinAssets.preload(loader);
      CompletableFuture<AssetBundle> start = CompletableFuture.supplyAsync(() -> BuiltinAssets.take(loader));

      assertThat(loader.entered.await(5, TimeUnit.SECONDS)).isTrue();
      Thread.sleep(100);
      assertThat(start).isNotDone();

      release.countDown();
      AssetBundle bundle = start.get(5, TimeUnit.SECONDS);
      assertThat(bundle.entries()).extracting(AssetEntry::path).containsExactlyElementsOf(FILES);
      for (AssetEntry entry : bundle.entries()) {
        assertThat(bundle.read(entry)).isEqualTo(Files.readAllBytes(root.resolve("assets/adapt/" + entry.path())));
      }
      assertThat(loader.workerThread.get()).isNotEqualTo(Thread.currentThread().getName());
    }
  }

  @Test
  void aPreloadIsTakenOnceAndAnotherLoaderReadsItsOwn() throws Exception {
    writeArt();
    try (URLClassLoader preloaded = new URLClassLoader(new URL[]{root.toUri().toURL()}, null);
         URLClassLoader other = new URLClassLoader(new URL[0], null)) {
      BuiltinAssets.preload(preloaded);

      assertThat(BuiltinAssets.take(other).entries()).isEmpty();
      assertThat(BuiltinAssets.take(preloaded).entries()).hasSize(FILES.size());
    }
  }

  @Test
  void aFailedWorkerFailsTheStartWithItsOwnError() throws Exception {
    Files.createDirectories(root.resolve(BuiltinAssets.INDEX).getParent());
    Files.writeString(root.resolve(BuiltinAssets.INDEX), "textures/gui/skill/agility.png\n");
    try (FailingLoader loader = new FailingLoader(root)) {
      BuiltinAssets.preload(loader);

      assertThatThrownBy(() -> BuiltinAssets.take(loader)).isInstanceOf(IllegalStateException.class)
          .hasMessage("index unreadable");
    }
  }

  @Test
  void theCatalogShowsTheBundleWholeOrNotAtAll() throws Exception {
    writeArt();
    try (URLClassLoader loader = new URLClassLoader(new URL[]{root.toUri().toURL()}, null)) {
      BuiltinAssets.preload(loader);
      AdaptAssetCatalog catalog = new AdaptAssetCatalog(new SkillLooks() {
        @Override
        public List<Id> ids() {
          return List.of();
        }

        @Override
        public Optional<SkillLook> look(Id skill) {
          return Optional.empty();
        }
      }, (String error) -> {
        throw new AssertionError(error);
      });
      List<Integer> seen = new ArrayList<>();
      catalog.subscribe((AssetCatalog changed) -> seen.add(catalog.files().size()));
      Map<String, AdaptAssetCatalog.StoredFile> before = catalog.files();

      catalog.install(BuiltinAssets.take(loader), Id.ADAPT);

      assertThat(before).isEmpty();
      assertThat(seen).containsExactly(FILES.size());
      for (String file : FILES) {
        assertThat(catalog.files()).containsKey("adapt:" + file);
      }
    }
  }

  private void writeArt() throws IOException {
    for (int index = 0; index < FILES.size(); index++) {
      Path file = root.resolve("assets/adapt/" + FILES.get(index));
      Files.createDirectories(file.getParent());
      Files.write(file, MemoryBundle.png(16, 16, 0xFF000000 | index));
    }
    Files.writeString(root.resolve(BuiltinAssets.INDEX), String.join("\n", FILES) + "\n");
  }

  /** Holds the worker at its first lookup until released. */
  private static final class GatedLoader extends URLClassLoader {
    private final CountDownLatch release;
    private final CountDownLatch entered = new CountDownLatch(1);
    private final AtomicReference<String> workerThread = new AtomicReference<>();

    GatedLoader(Path location, CountDownLatch release) throws IOException {
      super(new URL[]{location.toUri().toURL()}, null);
      this.release = release;
    }

    @Override
    public URL getResource(String name) {
      if (BuiltinAssets.INDEX.equals(name)) {
        workerThread.set(Thread.currentThread().getName());
        entered.countDown();
        try {
          release.await();
        } catch (InterruptedException interrupted) {
          Thread.currentThread().interrupt();
        }
      }
      return super.getResource(name);
    }
  }

  private static final class FailingLoader extends URLClassLoader {
    FailingLoader(Path location) throws IOException {
      super(new URL[]{location.toUri().toURL()}, null);
    }

    @Override
    public URL getResource(String name) {
      throw new IllegalStateException("index unreadable");
    }
  }
}
