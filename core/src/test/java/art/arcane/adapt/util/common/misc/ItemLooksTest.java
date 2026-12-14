package art.arcane.adapt.util.common.misc;

import art.arcane.adapt.api.mutation.MutationTool;
import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.engine.asset.PngImages;
import art.arcane.adapt.engine.item.look.ItemLook;
import art.arcane.adapt.engine.item.look.ItemLookFiles;
import art.arcane.adapt.engine.item.look.VanillaItems;
import art.arcane.adapt.engine.mutation.tool.MutationTools;
import art.arcane.adapt.engine.skill.LegacyContentNames;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeGameContent;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every mutation tool and chalk wand has a look on its own material; every look, live or retired, has a row in the
 * ledger that never changes, a distinct number, a 16x16 texture the client mod and the pack ship, and vanilla art to
 * fall back to on every supported release.
 */
class ItemLooksTest {
  private static final Path TEXTURES = Path.of("../adapters/client-common/src/main/resources/assets/adapt/textures/item");

  @TempDir
  Path dataFolder;

  @Test
  void everyToolHasALookOnItsMaterial() {
    TestPlatform platform = TestPlatform.builder(dataFolder).build();
    platform.host().runGame(FakeGameContent.v26_3());
    List<String> wrong = new ArrayList<>();
    try (TestAdapt adapt = TestAdapt.start(platform, new BuiltinAddon())) {
      for (MutationTool<?> tool : MutationTools.all(adapt.core().getAdaptServer().getSkillRegistry())) {
        ItemLook look = ItemLooks.look(LegacyContentNames.of(tool.item().id()));
        if (look == null || !look.material().equals(tool.item().baseItem())) {
          wrong.add(tool.item().id() + " on " + tool.item().baseItem());
        }
      }
    }
    for (String chalk : List.of(ChalkWandItem.WAND_LOOK, ChalkWandItem.TAPE_LOOK)) {
      if (ItemLooks.number(chalk) == 0) {
        wrong.add(chalk);
      }
    }
    assertThat(wrong).as("tools without a look").isEmpty();
  }

  @Test
  void theLedgerOnlyEverGrows() {
    List<ItemLook> ledger = ItemLookLedger.rows();
    List<ItemLook> drawn = ItemLooks.drawn();
    assertThat(ledger.stream().filter((ItemLook row) -> !drawn.contains(row)).toList())
        .as("ledger rows no look matches any more: an entry never changes, retire it and add a new one").isEmpty();
    assertThat(drawn.stream().filter((ItemLook look) -> !ledger.contains(look)).toList())
        .as("looks without a ledger row: append one to " + ItemLookLedger.RESOURCE).isEmpty();
    assertThat(ledger.stream().map(ItemLook::number).distinct().count()).as("ledger numbers").isEqualTo(ledger.size());
  }

  @Test
  void aRetiredLookIsNoLongerStamped() {
    for (ItemLook retired : ItemLooks.RETIRED) {
      assertThat(ItemLooks.number(retired.id().path())).as(retired.toString()).isNotEqualTo(retired.number());
    }
  }

  @Test
  void numbersAreDistinctAndExactAsFloats() {
    Set<Integer> numbers = new HashSet<>();
    for (ItemLook look : ItemLooks.drawn()) {
      assertThat(numbers.add(look.number())).as(look.id().toString()).isTrue();
      assertThat((int) (float) look.number()).as("custom model data as a float on 26.x").isEqualTo(look.number());
      assertThat(look.number()).as("built-in numbers stay below the addon range").isLessThan(ItemLooks.ADDON_FIRST);
    }
  }

  @Test
  void everyLookHasASixteenPixelTexture() throws IOException {
    List<String> wrong = new ArrayList<>();
    for (ItemLook look : ItemLooks.drawn()) {
      Path png = TEXTURES.resolve(look.id().path() + ".png");
      int[] size = Files.isRegularFile(png) ? PngImages.size(Files.readAllBytes(png)) : null;
      if (size == null || size[0] != 16 || size[1] != 16) {
        wrong.add(look.id().path());
      }
    }
    assertThat(wrong).as("looks without a 16x16 textures/item/<key>.png").isEmpty();
  }

  @Test
  void everyLookIsGeneratedForEveryRelease() {
    VanillaItems vanilla = VanillaItems.builtin();
    for (ItemLookFiles.Family family : ItemLookFiles.Family.values()) {
      for (VanillaItems.Release release : vanilla.releases(family)) {
        Map<String, byte[]> files = ItemLookFiles.files(release, ItemLooks.drawn(), vanilla);
        String folder = family == ItemLookFiles.Family.MODERN ? "items/" : "models/item/";
        String marker = family == ItemLookFiles.Family.MODERN ? "\"threshold\": " : "\"custom_model_data\": ";
        for (ItemLook look : ItemLooks.drawn()) {
          assertThat(files).as(release + " model of " + look.id()).containsKey(look.modelPath());
          String material = "assets/minecraft/" + folder + look.material().path() + ".json";
          assertThat(files).as(release + " " + look.material()).containsKey(material);
          assertThat(new String(files.get(material))).as(release + " " + look.id()).contains(marker + look.number());
        }
      }
    }
  }

  @Test
  void addonNumbersAreStableAndInTheirRange() {
    int number = ItemLooks.addonNumber(Id.of("example", "lantern"));
    assertThat(number).isEqualTo(ItemLooks.addonNumber(Id.of("example", "lantern")));
    assertThat(number).isBetween(ItemLooks.ADDON_FIRST, ItemLooks.ADDON_FIRST + ItemLooks.ADDON_SPAN - 1);
    assertThat(ItemLooks.ADDON_FIRST + ItemLooks.ADDON_SPAN).isLessThanOrEqualTo(ItemLook.MAX_NUMBER);
  }
}
