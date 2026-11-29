package art.arcane.adapt.engine.item.look;

import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The generated files for a fixed set of looks match the golden copies in {@value #GOLDEN}: two neighbouring looks and
 * a lone handheld one on a stick, one on the compass (whose vanilla art dispatches on its own), one on a block item and
 * one on a material vanilla does not have. Run with {@code -PupdateItemLookGolden} to rewrite them after a deliberate
 * change, then read the diff.
 */
class ItemLookFilesTest {
  private static final String GOLDEN = "src/test/resources/art/arcane/adapt/engine/item/look/golden";
  private static final List<ItemLook> LOOKS = List.of(
      new ItemLook(Id.adapt("first"), Id.minecraft("stick"), LookModel.GENERATED, 100),
      new ItemLook(Id.adapt("second"), Id.minecraft("stick"), LookModel.GENERATED, 101),
      new ItemLook(Id.of("example", "wand"), Id.minecraft("stick"), LookModel.HANDHELD, 200),
      new ItemLook(Id.adapt("needle"), Id.minecraft("compass"), LookModel.GENERATED, 300),
      new ItemLook(Id.adapt("bale"), Id.minecraft("hay_block"), LookModel.GENERATED, 400),
      new ItemLook(Id.adapt("ghost"), Id.minecraft("no_such_item"), LookModel.GENERATED, 500));

  @Test
  void generatedFilesMatchTheGoldenCopies() throws IOException {
    boolean write = Boolean.getBoolean("adapt.updateItemLookGolden");
    List<String> wrong = new ArrayList<>();
    for (ItemLookFiles.Family family : ItemLookFiles.Family.values()) {
      Path root = Path.of(GOLDEN, family.name().toLowerCase(Locale.ROOT));
      Map<String, byte[]> files = ItemLookFiles.files(family, LOOKS, VanillaItems.builtin());
      if (write) {
        for (Map.Entry<String, byte[]> file : files.entrySet()) {
          Files.createDirectories(root.resolve(file.getKey()).getParent());
          Files.write(root.resolve(file.getKey()), file.getValue());
        }
      }
      TreeSet<String> golden = new TreeSet<>();
      try (Stream<Path> walk = Files.walk(root)) {
        walk.filter(Files::isRegularFile).forEach((Path path) -> golden.add(root.relativize(path).toString().replace('\\', '/')));
      }
      assertThat(files.keySet()).as(family + " files").containsExactlyElementsOf(golden);
      for (Map.Entry<String, byte[]> file : files.entrySet()) {
        String expected = Files.readString(root.resolve(file.getKey()), StandardCharsets.UTF_8);
        if (!expected.equals(new String(file.getValue(), StandardCharsets.UTF_8))) {
          wrong.add(family + " " + file.getKey());
        }
      }
    }
    assertThat(wrong).as("files that differ from their golden copy").isEmpty();
  }

  @Test
  void theSameLooksGiveTheSameBytes() {
    for (ItemLookFiles.Family family : ItemLookFiles.Family.values()) {
      Map<String, byte[]> first = ItemLookFiles.files(family, LOOKS, VanillaItems.builtin());
      Map<String, byte[]> second = ItemLookFiles.files(family, List.of(LOOKS.get(5), LOOKS.get(3), LOOKS.get(1), LOOKS.get(0),
          LOOKS.get(4), LOOKS.get(2)), VanillaItems.builtin());
      assertThat(second.keySet()).isEqualTo(first.keySet());
      for (String path : first.keySet()) {
        assertThat(second.get(path)).as(path).isEqualTo(first.get(path));
      }
    }
  }

  @Test
  void aMaterialVanillaLacksGetsNoFile() {
    for (ItemLookFiles.Family family : ItemLookFiles.Family.values()) {
      assertThat(ItemLookFiles.files(family, LOOKS, VanillaItems.builtin()).keySet())
          .noneMatch((String path) -> path.contains("no_such_item") || path.contains("ghost"));
    }
  }
}
