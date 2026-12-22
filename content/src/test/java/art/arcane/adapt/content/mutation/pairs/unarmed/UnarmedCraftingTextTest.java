package art.arcane.adapt.content.mutation.pairs.unarmed;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/** The Unarmed and Crafting lang tables name the three abilities and carry the lines their code reads. */
class UnarmedCraftingTextTest {
  private static final String PAIRS = "adapt/lang/pairs/unarmed/en_US.toml";

  @Test
  void scrapTemperNamesTheGestureThreeStatsAndItsMessages() throws IOException {
    String table = table("[mutated.signature.unarmed.crafting.first]");

    assertThat(table).contains("name = \"Scrap Temper\"").contains("usage = ").contains("lore1 = \"Temper held at most\"")
        .contains("lore2 = \"Bonus damage per punch\"").contains("lore3 = \"Armor ignored\"")
        .contains("confirm = ").contains("held = \"Temper {temper}/{cap}\"").contains("full = ");
  }

  @Test
  void strippedForPartsCarriesTwoStats() throws IOException {
    String table = table("[mutated.signature.unarmed.crafting.second]");

    assertThat(table).contains("name = \"Stripped for Parts\"").contains("lore1 = \"Shrapnel radius\"")
        .contains("lore2 = \"Temper kept per piece\"").doesNotContain("lore3");
  }

  @Test
  void tailoredFitCarriesOneStat() throws IOException {
    String table = table("[mutated.signature.unarmed.crafting.third]");

    assertThat(table).contains("name = \"Tailored Fit\"").contains("lore1 = \"Armor that fits\"").doesNotContain("lore2");
  }

  @Test
  void theOldAbilitiesAreGone() throws IOException {
    String all = read();

    assertThat(all).doesNotContain("Knuckle Breakdown").doesNotContain("Mindful Craft").doesNotContain("Padded Cannon");
  }

  private static String table(String header) throws IOException {
    String all = read();
    int from = all.indexOf(header);
    assertThat(from).isNotNegative();
    int to = all.indexOf("\n[", from + header.length());
    return all.substring(from, to < 0 ? all.length() : to);
  }

  private static String read() throws IOException {
    try (InputStream in = UnarmedCraftingTextTest.class.getClassLoader().getResourceAsStream(PAIRS)) {
      assertThat(in).isNotNull();
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
