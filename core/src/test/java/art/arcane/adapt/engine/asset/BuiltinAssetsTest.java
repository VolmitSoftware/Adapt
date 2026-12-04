package art.arcane.adapt.engine.asset;

import art.arcane.adapt.api.asset.AssetBundle;
import art.arcane.adapt.api.asset.AssetEntry;
import art.arcane.adapt.api.asset.AssetKind;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BuiltinAssetsTest {
  @TempDir
  Path root;

  @Test
  void theIndexListsTheBundleAndEachFileReads() throws IOException {
    byte[] icon = MemoryBundle.png(16, 16, 0xFF123456);
    Path sprite = root.resolve("assets/adapt/textures/gui/skill/agility.png");
    Files.createDirectories(sprite.getParent());
    Files.write(sprite, icon);
    Files.writeString(root.resolve(BuiltinAssets.INDEX), "textures/gui/skill/agility.png\n\n");

    try (URLClassLoader loader = new URLClassLoader(new URL[]{root.toUri().toURL()}, null)) {
      AssetBundle bundle = BuiltinAssets.bundle(loader);
      assertThat(bundle.namespace()).isEqualTo("adapt");
      assertThat(bundle.entries()).containsExactly(
          new AssetEntry(AssetKind.SPRITE, Id.adapt("gui/skill/agility"), "textures/gui/skill/agility.png"));
      assertThat(bundle.read(bundle.entries().get(0))).isEqualTo(icon);
    }
  }

  @Test
  void aLoaderWithoutTheIndexGivesAnEmptyBundle() throws IOException {
    try (URLClassLoader loader = new URLClassLoader(new URL[]{root.toUri().toURL()}, null)) {
      assertThat(BuiltinAssets.bundle(loader).entries()).isEmpty();
    }
  }

  @Test
  void aJarIsOpenedOnceInsteadOfOneLookupPerFile() throws IOException {
    Map<String, byte[]> files = new LinkedHashMap<>();
    for (int index = 0; index < 40; index++) {
      files.put("textures/gui/adaptation/a" + index + ".png", MemoryBundle.png(16, 16, 0xFF000000 | index));
    }
    Path jar = jar(files);

    try (CountingLoader loader = new CountingLoader(jar)) {
      AssetBundle bundle = BuiltinAssets.bundle(loader);
      for (AssetEntry entry : bundle.entries()) {
        assertThat(bundle.read(entry)).isEqualTo(files.get(entry.path()));
      }
      assertThat(bundle.entries()).hasSize(40);
      assertThat(loader.lookups.get()).isLessThanOrEqualTo(4);
    }
  }

  @Test
  void aFolderIsReadBesideTheIndexWithoutLoaderLookups() throws IOException {
    byte[] icon = MemoryBundle.png(16, 16, 0xFF654321);
    Path sprite = root.resolve("assets/adapt/textures/gui/skill/axes.png");
    Files.createDirectories(sprite.getParent());
    Files.write(sprite, icon);
    Files.writeString(root.resolve(BuiltinAssets.INDEX), "textures/gui/skill/axes.png\n");

    try (CountingLoader loader = new CountingLoader(root)) {
      AssetBundle bundle = BuiltinAssets.bundle(loader);
      assertThat(bundle.read(bundle.entries().get(0))).isEqualTo(icon);
      assertThat(loader.lookups.get()).isLessThanOrEqualTo(4);
    }
  }

  @Test
  void artKeptInAnotherFolderThanTheIndexStillReads() throws IOException {
    Path index = root.resolve("index");
    Path art = root.resolve("art");
    byte[] icon = MemoryBundle.png(16, 16, 0xFF111111);
    Path sprite = art.resolve("assets/adapt/textures/gui/skill/rift.png");
    Files.createDirectories(sprite.getParent());
    Files.write(sprite, icon);
    Files.createDirectories(index.resolve(BuiltinAssets.INDEX).getParent());
    Files.writeString(index.resolve(BuiltinAssets.INDEX), "textures/gui/skill/rift.png\n");

    try (URLClassLoader loader = new URLClassLoader(new URL[]{index.toUri().toURL(), art.toUri().toURL()}, null)) {
      AssetBundle bundle = BuiltinAssets.bundle(loader);
      assertThat(bundle.read(bundle.entries().get(0))).isEqualTo(icon);
    }
  }

  @Test
  void aListedFileThatIsMissingFailsOnlyItsOwnRead() throws IOException {
    Map<String, byte[]> files = new LinkedHashMap<>();
    files.put("textures/gui/skill/agility.png", MemoryBundle.png(16, 16, 0xFF222222));
    Path jar = jar(files, "textures/gui/skill/agility.png\ntextures/gui/skill/missing.png\n");

    try (CountingLoader loader = new CountingLoader(jar)) {
      AssetBundle bundle = BuiltinAssets.bundle(loader);
      assertThat(bundle.read(bundle.entries().get(0))).isEqualTo(files.get("textures/gui/skill/agility.png"));
      assertThatThrownBy(() -> bundle.read(bundle.entries().get(1))).hasMessageContaining("missing.png");
    }
  }

  @Test
  void packedPixelsReadAsTheirPngAndTheOtherFilesStillReadFromTheJar() throws IOException {
    int[] pixels = new int[4 * 2];
    for (int index = 0; index < pixels.length; index++) {
      pixels[index] = index == 3 ? 0x00ABCDEF : 0xFF000000 | index * 0x102030;
    }
    byte[] source = PngImages.encode(4, 2, pixels);
    byte[] theme = "{}".getBytes(StandardCharsets.UTF_8);
    Map<String, byte[]> files = new LinkedHashMap<>();
    files.put("themes/agility.json", theme);
    Path jar = jar(files, "textures/gui/skill/agility.png\nthemes/agility.json\n",
        Map.of("textures/gui/skill/agility.png", new AssetPixels.Image(4, 2, pixels)));

    try (CountingLoader loader = new CountingLoader(jar)) {
      AssetBundle bundle = BuiltinAssets.bundle(loader);
      byte[] read = bundle.read(bundle.entries().get(0));
      assertThat(read).isEqualTo(AssetPixels.canonical(source));
      assertThat(PngImages.decode(read)).isEqualTo(pixels);
      assertThat(bundle.read(bundle.entries().get(1))).isEqualTo(theme);
      assertThat(loader.lookups.get()).isLessThanOrEqualTo(4);
    }
  }

  private Path jar(Map<String, byte[]> files) throws IOException {
    return jar(files, String.join("\n", files.keySet()) + "\n");
  }

  private Path jar(Map<String, byte[]> files, String index) throws IOException {
    return jar(files, index, Map.of());
  }

  private Path jar(Map<String, byte[]> files, String index, Map<String, AssetPixels.Image> packed) throws IOException {
    Path jar = root.resolve("adapt.jar");
    try (OutputStream raw = Files.newOutputStream(jar); ZipOutputStream zip = new ZipOutputStream(raw)) {
      zip.putNextEntry(new ZipEntry(BuiltinAssets.INDEX));
      zip.write(index.getBytes(StandardCharsets.UTF_8));
      zip.closeEntry();
      if (!packed.isEmpty()) {
        zip.putNextEntry(new ZipEntry(AssetPixels.BUILTIN));
        DataOutputStream data = new DataOutputStream(zip);
        data.writeInt(packed.size());
        List<List<Integer>> palettes = new ArrayList<>();
        for (Map.Entry<String, AssetPixels.Image> image : packed.entrySet()) {
          List<Integer> palette = new ArrayList<>(new LinkedHashSet<>(Arrays.stream(image.getValue().pixels()).boxed().toList()));
          palettes.add(palette);
          data.writeUTF(image.getKey());
          data.writeShort(image.getValue().width());
          data.writeShort(image.getValue().height());
          data.writeShort(palette.size());
          for (int colour : palette) {
            data.writeInt(colour);
          }
        }
        int image = 0;
        for (AssetPixels.Image packedImage : packed.values()) {
          List<Integer> palette = palettes.get(image++);
          for (int pixel : packedImage.pixels()) {
            data.writeByte(palette.indexOf(pixel));
          }
        }
        data.flush();
        zip.closeEntry();
      }
      for (Map.Entry<String, byte[]> file : files.entrySet()) {
        zip.putNextEntry(new ZipEntry("assets/adapt/" + file.getKey()));
        zip.write(file.getValue());
        zip.closeEntry();
      }
    }
    return jar;
  }

  /** A class loader that counts every resource lookup made through it. */
  private static final class CountingLoader extends URLClassLoader {
    private final AtomicInteger lookups = new AtomicInteger();

    CountingLoader(Path location) throws IOException {
      super(new URL[]{location.toUri().toURL()}, null);
    }

    @Override
    public URL getResource(String name) {
      lookups.incrementAndGet();
      return super.getResource(name);
    }

    @Override
    public InputStream getResourceAsStream(String name) {
      lookups.incrementAndGet();
      return super.getResourceAsStream(name);
    }
  }
}
