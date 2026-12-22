package art.arcane.adapt.engine.item.look;

import art.arcane.adapt.platform.value.Id;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The generated files for a fixed set of looks match the golden copies in {@value #GOLDEN}: two neighbouring looks and
 * a lone handheld one on a stick, one on the compass (whose vanilla art dispatches on its own), one on a block item and
 * one on a material vanilla does not have, on the oldest release of each asset format. Run with
 * {@code -PupdateItemLookGolden} to rewrite them after a deliberate change, then read the diff. The pack's overlays are
 * checked against a made-up vanilla history in which items change, appear and go away.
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
  /** The golden folder of each asset format and the release its files are generated for. */
  private static final Map<String, String> GOLDEN_RELEASES = Map.of("legacy", "1.20.1", "modern", "26.1.2");
  private static final String HISTORY = """
      {"legacy": [{"version": "1.20.1", "format": 15, "items": {"stick": "handheld"}}],
       "modern": [
        {"version": "26.1.2", "format": 84, "items": {"stick": "item", "hay_block": "block"}},
        {"version": "26.2", "format": 88, "items": {"stick": {"model": {"type": "minecraft:model", "model": "minecraft:item/stick_two"}}}},
        {"version": "26.3", "format": 97, "items": {"compass": "item"}},
        {"version": "26.4.1", "format": 104, "items": {"stick": {"model": {"type": "minecraft:model", "model": "minecraft:item/stick_four"}},
          "hay_block": null}}]}
      """;
  private static final String STICK = "assets/minecraft/items/stick.json";

  @Test
  void generatedFilesMatchTheGoldenCopies() throws IOException {
    boolean write = Boolean.getBoolean("adapt.updateItemLookGolden");
    List<String> wrong = new ArrayList<>();
    VanillaItems vanilla = VanillaItems.builtin();
    for (Map.Entry<String, String> golden : GOLDEN_RELEASES.entrySet()) {
      String family = golden.getKey();
      Path root = Path.of(GOLDEN, family);
      Map<String, byte[]> files = ItemLookFiles.files(vanilla.release(golden.getValue()), LOOKS, vanilla);
      if (write) {
        for (Map.Entry<String, byte[]> file : files.entrySet()) {
          Files.createDirectories(root.resolve(file.getKey()).getParent());
          Files.write(root.resolve(file.getKey()), file.getValue());
        }
      }
      TreeSet<String> stored = new TreeSet<>();
      try (Stream<Path> walk = Files.walk(root)) {
        walk.filter(Files::isRegularFile).forEach((Path path) -> stored.add(root.relativize(path).toString().replace('\\', '/')));
      }
      assertThat(files.keySet()).as(family + " files").containsExactlyElementsOf(stored);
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
    VanillaItems vanilla = VanillaItems.builtin();
    for (String version : GOLDEN_RELEASES.values()) {
      Map<String, byte[]> first = ItemLookFiles.files(vanilla.release(version), LOOKS, vanilla);
      Map<String, byte[]> second = ItemLookFiles.files(vanilla.release(version), List.of(LOOKS.get(5), LOOKS.get(3),
          LOOKS.get(1), LOOKS.get(0), LOOKS.get(4), LOOKS.get(2)), vanilla);
      assertThat(second.keySet()).isEqualTo(first.keySet());
      for (String path : first.keySet()) {
        assertThat(second.get(path)).as(path).isEqualTo(first.get(path));
      }
    }
  }

  @Test
  void aMaterialVanillaLacksGetsNoFile() {
    VanillaItems vanilla = VanillaItems.builtin();
    for (String version : GOLDEN_RELEASES.values()) {
      assertThat(ItemLookFiles.files(vanilla.release(version), LOOKS, vanilla).keySet())
          .noneMatch((String path) -> path.contains("no_such_item") || path.contains("ghost"));
    }
  }

  @Test
  void eachReleaseResolvesToTheFileOfItsOwnVanillaArt() throws IOException {
    VanillaItems history = VanillaItems.read(new ByteArrayInputStream(HISTORY.getBytes(StandardCharsets.UTF_8)));
    ItemLookFiles.Pack pack = ItemLookFiles.pack(LOOKS, history);

    assertThat(pack.overlays()).containsExactly(new ItemLookFiles.Overlay("adapt_items_88", 88),
        new ItemLookFiles.Overlay("adapt_items_97", 97), new ItemLookFiles.Overlay("adapt_items_104", 104));
    assertThat(pack.files().keySet().stream().filter((String path) -> path.startsWith(ItemLookFiles.OVERLAY)).toList())
        .containsExactly("adapt_items_104/" + STICK, "adapt_items_88/" + STICK, "adapt_items_97/assets/minecraft/items/compass.json");
    assertThat(resolve(pack, STICK, 84)).isEqualTo(STICK);
    assertThat(resolve(pack, STICK, 88)).isEqualTo("adapt_items_88/" + STICK);
    assertThat(resolve(pack, STICK, 97)).isEqualTo("adapt_items_88/" + STICK);
    assertThat(resolve(pack, STICK, 104)).isEqualTo("adapt_items_104/" + STICK);
    assertThat(resolve(pack, "assets/minecraft/items/compass.json", 88)).isNull();
    assertThat(pack.files()).as("the model of a look whose material only a later release has").containsKey(LOOKS.get(3).modelPath());

    for (VanillaItems.Release release : history.releases(ItemLookFiles.Family.MODERN)) {
      for (String item : List.of("stick", "compass", "hay_block")) {
        JsonObject vanilla = history.definition(item, release);
        if (vanilla == null) {
          continue;
        }
        String path = resolve(pack, "assets/minecraft/items/" + item + ".json", release.format());
        assertThat(path).as(item + " on " + release.version()).isNotNull();
        JsonObject resolved = JsonParser.parseString(new String(pack.files().get(path), StandardCharsets.UTF_8)).getAsJsonObject();
        assertThat(fallbacks(resolved)).as(item + " on " + release.version()).containsOnly(vanilla.get("model"));
      }
    }
  }

  @Test
  void aRetiredLookKeepsItsNumberWhileTheLiveOneSharingItsKeyDrawsTheModel() {
    ItemLook live = new ItemLook(Id.adapt("home"), Id.minecraft("oak_door"), LookModel.HANDHELD, 2);
    ItemLook retired = new ItemLook(Id.adapt("home"), Id.minecraft("red_bed"), LookModel.GENERATED, 1);
    VanillaItems vanilla = VanillaItems.builtin();
    Map<String, byte[]> files = ItemLookFiles.files(vanilla.release("26.4.1"), List.of(live, retired), vanilla);

    assertThat(new String(files.get("assets/minecraft/items/red_bed.json"), StandardCharsets.UTF_8))
        .contains("\"threshold\": 1,").contains("adapt:item/home");
    assertThat(new String(files.get("assets/minecraft/items/oak_door.json"), StandardCharsets.UTF_8))
        .contains("\"threshold\": 2,").contains("adapt:item/home");
    assertThat(new String(files.get(live.modelPath()), StandardCharsets.UTF_8)).contains(LookModel.HANDHELD.parent());
  }

  /** The file a client on pack format {@code format} reads at {@code path}: the newest overlay's that applies, else the base. */
  static String resolve(ItemLookFiles.Pack pack, String path, int format) {
    String found = pack.files().containsKey(path) ? path : null;
    for (ItemLookFiles.Overlay overlay : pack.overlays()) {
      String inOverlay = overlay.directory() + "/" + path;
      if (overlay.minFormat() <= format && pack.files().containsKey(inOverlay)) {
        found = inOverlay;
      }
    }
    return found;
  }

  /** Every model a generated definition draws that is not a look's: its fallback and the one past each run of looks. */
  static List<JsonElement> fallbacks(JsonObject definition) {
    JsonObject dispatch = definition.getAsJsonObject("model");
    List<JsonElement> fallbacks = new ArrayList<>();
    fallbacks.add(dispatch.get("fallback"));
    for (JsonElement entry : dispatch.getAsJsonArray("entries")) {
      JsonObject model = entry.getAsJsonObject().getAsJsonObject("model");
      boolean look = model.has("model") && model.get("model").isJsonPrimitive() && !model.get("model").getAsString().startsWith("minecraft:");
      if (!look) {
        fallbacks.add(model);
      }
    }
    return fallbacks;
  }
}
