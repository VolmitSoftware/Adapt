package art.arcane.adapt.content.mutation.pairs.crafting;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting text names the gesture, the parent and the source item each ability actually needs. */
class CraftingTextTest {
  private static final String PAIRS = "adapt/lang/pairs/crafting/en_US.toml";
  private static final String ROOT = "adapt/lang/en_US.toml";

  @Test
  void unmakerSaysHowToCompact() throws IOException {
    assertThat(value(ROOT, "[upgrade.crafting.unmaker]", "usage")).isEqualTo("Sneak + swap hands to compact");
  }

  @Test
  void grandArtisanSaysHowToReforge() throws IOException {
    assertThat(value(ROOT, "[upgrade.crafting.grand_artisan]", "usage"))
        .isEqualTo("Smithing table: the gear and its base material, no template. Number keys pick a roll");
  }

  @Test
  void bloodSetCraftSaysHowToKeepAGlobe() throws IOException {
    assertThat(value(PAIRS, "[mutated.signature.crafting.tragoul.first]", "usage"))
        .isEqualTo("Sneak over a Bone Harvest blood globe to keep it");
  }

  @Test
  void wornInBootsPromisesNoMarathonerSaving() throws IOException {
    assertThat(value(PAIRS, "[mutated.signature.crafting.agility.first]", "description")).doesNotContain("Marathoner");
  }

  @Test
  void petCollarSaysPetsInLoadedChunksAndHowToCollar() throws IOException {
    assertThat(value(PAIRS, "[mutated.signature.crafting.taming.third]", "description"))
        .doesNotContain("anywhere in the world").contains("loaded");
    assertThat(value(PAIRS, "[mutated.signature.crafting.taming.third]", "usage"))
        .isEqualTo("Right-click your pet with a collar; sneak + right-click the air with one to call them");
  }

  @Test
  void fuelSurgeExplainsTheCrookGestureAndThePerGolemCost() throws IOException {
    assertThat(value(PAIRS, "[mutated.signature.crafting.golemancy.third]", "description"))
        .contains("Sneak and right-click air", "Artificer's Crook", "iron nuggets per golem");
  }

  @Test
  void feltLiningSaysWalkSprintAndJumpNeedNothingToSeeYou() throws IOException {
    assertThat(value(PAIRS, "[mutated.signature.crafting.stealth.first]", "description"))
        .contains("walk").contains("sprint").contains("jump").contains("nothing sees you");
  }

  @Test
  void practicedHandsNamesWhatItSpeedsUp() throws IOException {
    assertThat(value(PAIRS, "[mutated.signature.crafting.chronos.second]", "description"))
        .contains("Food").contains("crossbows").contains("shields");
  }

  @Test
  void billOfMaterialsExplainsWithdrawalsAndReturnsAndPrefabCrateNamesTheTemplateSource() throws IOException {
    assertThat(value(PAIRS, "[mutated.signature.crafting.architect.second]", "description"))
        .contains("ender chest", "containers", "go back into the chest they came from");
    assertThat(value(ROOT, "[mutated.signature.crafting.architect.first]", "description")).contains("Skyhook");
  }

  @Test
  void chiselKitAndClockworkDoubleSayHowToUseThem() throws IOException {
    assertThat(value(PAIRS, "[mutated.signature.crafting.pickaxe.third]", "usage")).isEqualTo("Right-click an ore with the chisel");
    assertThat(value(PAIRS, "[mutated.signature.crafting.chronos.first]", "usage"))
        .isEqualTo("Sneak and left-click air holding a clock.");
  }

  @Test
  void deconstructionAndProvisionerSayWhatTheyReallyDo() throws IOException {
    assertThat(value(ROOT, "[crafting.deconstruction]", "description")).contains("half of its main material");
    assertThat(value(ROOT, "[crafting.provisioner]", "description")).contains("near the furnace");
  }

  private static String value(String resource, String header, String key) throws IOException {
    List<String> lines = lines(resource);
    int at = lines.indexOf(header);
    assertThat(at).as(header).isNotNegative();
    for (int index = at + 1; index < lines.size() && !lines.get(index).startsWith("["); index++) {
      String line = lines.get(index);
      if (line.startsWith(key + " = \"")) {
        return line.substring(key.length() + 4, line.length() - 1);
      }
    }
    return "";
  }

  private static List<String> lines(String resource) throws IOException {
    try (InputStream in = CraftingTextTest.class.getClassLoader().getResourceAsStream(resource)) {
      assertThat(in).as(resource).isNotNull();
      return List.of(new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n"));
    }
  }
}
