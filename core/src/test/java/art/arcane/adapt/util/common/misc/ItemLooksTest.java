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
 * Every mutation tool and chalk wand has a look on its own material; every look has a distinct number, a 16x16
 * texture the client mod and the pack ship, and vanilla art to fall back to in both asset formats.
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
  void existingLooksKeepTheirNumbers() {
    assertThat(ItemLooks.number("tool-agility-grappling-line")).isEqualTo(4_902_900);
    assertThat(ItemLooks.number("tool-excavation-grading-stakes")).isEqualTo(4_902_906);
    assertThat(ItemLooks.number("chalk-arc-bow")).isEqualTo(4_902_923);
    assertThat(ItemLooks.number("experience-orb")).isEqualTo(4_902_925);
  }

  @Test
  void numbersAreDistinctAndExactAsFloats() {
    Set<Integer> numbers = new HashSet<>();
    for (ItemLook look : ItemLooks.LOOKS) {
      assertThat(numbers.add(look.number())).as(look.id().toString()).isTrue();
      assertThat((int) (float) look.number()).as("custom model data as a float on 26.x").isEqualTo(look.number());
      assertThat(look.number()).as("built-in numbers stay below the addon range").isLessThan(ItemLooks.ADDON_FIRST);
    }
  }

  @Test
  void everyLookHasASixteenPixelTexture() throws IOException {
    List<String> wrong = new ArrayList<>();
    for (ItemLook look : ItemLooks.LOOKS) {
      Path png = TEXTURES.resolve(look.id().path() + ".png");
      int[] size = Files.isRegularFile(png) ? PngImages.size(Files.readAllBytes(png)) : null;
      if (size == null || size[0] != 16 || size[1] != 16) {
        wrong.add(look.id().path());
      }
    }
    assertThat(wrong).as("looks without a 16x16 textures/item/<key>.png").isEmpty();
  }

  @Test
  void everyLookIsGeneratedForEveryVersionFamily() {
    for (ItemLookFiles.Family family : ItemLookFiles.Family.values()) {
      Map<String, byte[]> files = ItemLookFiles.files(family, ItemLooks.LOOKS, VanillaItems.builtin());
      String folder = family == ItemLookFiles.Family.MODERN ? "items/" : "models/item/";
      for (ItemLook look : ItemLooks.LOOKS) {
        assertThat(files).as(family + " model of " + look.id()).containsKey(look.modelPath());
        String material = "assets/minecraft/" + folder + look.material().path() + ".json";
        assertThat(files).as(family + " " + look.material()).containsKey(material);
        String marker = family == ItemLookFiles.Family.MODERN ? "\"threshold\": " : "\"custom_model_data\": ";
        assertThat(new String(files.get(material))).as(family + " " + look.id()).contains(marker + look.number());
      }
    }
  }

  @Test
  void noLookSitsOnAnItemWhoseVanillaArtDiffersBetweenVersions() {
    VanillaItems vanilla = VanillaItems.builtin();
    List<String> wrong = new ArrayList<>();
    for (ItemLook look : ItemLooks.LOOKS) {
      if (look.material().isMinecraft() && vanilla.varies(look.material().path())) {
        wrong.add(look.id().path() + " on " + look.material());
      }
    }
    assertThat(wrong).as("looks whose vanilla fallback only one client version can read").isEmpty();
  }

  @Test
  void addonNumbersAreStableAndInTheirRange() {
    int number = ItemLooks.addonNumber(Id.of("example", "lantern"));
    assertThat(number).isEqualTo(ItemLooks.addonNumber(Id.of("example", "lantern")));
    assertThat(number).isBetween(ItemLooks.ADDON_FIRST, ItemLooks.ADDON_FIRST + ItemLooks.ADDON_SPAN - 1);
    assertThat(ItemLooks.ADDON_FIRST + ItemLooks.ADDON_SPAN).isLessThanOrEqualTo(ItemLook.MAX_NUMBER);
  }
}
