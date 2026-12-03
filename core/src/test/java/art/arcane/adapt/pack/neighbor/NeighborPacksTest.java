package art.arcane.adapt.pack.neighbor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class NeighborPacksTest {
  @TempDir
  Path plugins;

  @Test
  void findsTheNewestPackZipInAKnownPluginFolder() throws IOException {
    Path old = NeighborFixtures.write(plugins.resolve("ItemsAdder/output/old.zip"), Map.of());
    Path generated = NeighborFixtures.write(plugins.resolve("ItemsAdder/output/generated.zip"),
        Map.of("assets/minecraft/items/paper.json", NeighborFixtures.THEIR_PAPER));
    Files.setLastModifiedTime(old, FileTime.fromMillis(1_000L));
    Files.setLastModifiedTime(generated, FileTime.fromMillis(2_000L));
    NeighborFixtures.write(plugins.resolve("Unknown/pack.zip"), Map.of());

    NeighborPacks packs = new NeighborPacks(plugins, plugins.resolve("Adapt"), List::of);
    List<NeighborPacks.Contents> read = NeighborPacks.read(packs.find());

    assertThat(read).singleElement().satisfies((NeighborPacks.Contents contents) -> {
      assertThat(contents.name()).isEqualTo("ItemsAdder");
      assertThat(contents.path()).isEqualTo(generated);
      assertThat(contents.items()).containsOnlyKeys("assets/minecraft/items/paper.json");
      assertThat(contents.shaders()).isEmpty();
    });
  }

  @Test
  void aZipThatIsNoPackIsPassedOverForTheNextOne() throws IOException {
    Path broken = plugins.resolve("CraftEngine/generated/half.zip");
    Files.createDirectories(broken.getParent());
    Files.writeString(broken, "not a zip", StandardCharsets.UTF_8);
    Files.setLastModifiedTime(broken, FileTime.fromMillis(9_000L));
    Path pack = NeighborFixtures.write(plugins.resolve("CraftEngine/generated/resource_pack.zip"), Map.of());
    Files.setLastModifiedTime(pack, FileTime.fromMillis(1_000L));

    List<NeighborPacks.Contents> read = NeighborPacks.read(new NeighborPacks(plugins, null, List::of).find());

    assertThat(read).singleElement().extracting(NeighborPacks.Contents::path).isEqualTo(pack);
  }

  @Test
  void aChangedZipChangesWhatIsFound() throws IOException {
    Path pack = NeighborFixtures.write(plugins.resolve("Nexo/pack/pack.zip"), Map.of());
    NeighborPacks packs = new NeighborPacks(plugins, null, List::of);
    List<NeighborPacks.Candidate> before = packs.find();
    assertThat(packs.find()).isEqualTo(before);

    Files.setLastModifiedTime(pack, FileTime.fromMillis(Files.getLastModifiedTime(pack).toMillis() + 5_000L));

    assertThat(packs.find()).isNotEqualTo(before);
  }

  @Test
  void adaptsOwnExportIsNeverANeighbour() {
    NeighborFixtures.write(plugins.resolve("Oraxen/pack/pack.zip"), Map.of());
    NeighborPacks packs = new NeighborPacks(plugins, plugins.resolve("Oraxen/pack"), List::of);

    assertThat(packs.find()).isEmpty();
  }

  @Test
  void listedPathsAreReadAsZipOrFolderAndSeeATextShader() throws IOException {
    Path zip = NeighborFixtures.write(plugins.resolve("elsewhere/server.zip"),
        Map.of("overlay_1/assets/minecraft/shaders/core/text.vsh", "void main() {}",
            "assets/minecraft/shaders/core/text.fsh", "void main() {}",
            "a/b/assets/minecraft/shaders/core/text.vsh", "void main() {}"));
    Path folder = plugins.resolve("elsewhere/unzipped");
    Files.createDirectories(folder.resolve("assets/minecraft/items"));
    Files.writeString(folder.resolve("pack.mcmeta"), NeighborFixtures.META, StandardCharsets.UTF_8);
    Files.writeString(folder.resolve("assets/minecraft/items/stick.json"), NeighborFixtures.THEIR_PAPER, StandardCharsets.UTF_8);
    Files.writeString(folder.resolve("assets/minecraft/items/broken.json"), "{", StandardCharsets.UTF_8);
    Files.createDirectories(folder.resolve("layer/assets/minecraft/shaders/core"));
    Files.writeString(folder.resolve("layer/assets/minecraft/shaders/core/rendertype_text.vsh"), "void main() {}", StandardCharsets.UTF_8);

    NeighborPacks packs = new NeighborPacks(plugins, null, () -> List.of(zip.toString(), folder.toString(), " ", "missing.zip"));
    List<NeighborPacks.Contents> read = NeighborPacks.read(packs.find());

    assertThat(read).extracting(NeighborPacks.Contents::name).containsExactly("server.zip", "unzipped");
    assertThat(read.get(0).shaders()).containsOnlyKeys("overlay_1/assets/minecraft/shaders/core/text.vsh");
    assertThat(read.get(1).items()).containsOnlyKeys("assets/minecraft/items/stick.json");
    assertThat(read.get(1).shaders()).containsOnlyKeys("layer/assets/minecraft/shaders/core/rendertype_text.vsh");
  }
}
