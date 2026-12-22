package art.arcane.adapt.content.mutation.pairs.axes;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/** The Axes and Crafting lang tables name the three abilities and carry the lines their code reads. */
class AxesCraftingTextTest {
  private static final String PAIRS = "adapt/lang/pairs/axes/en_US.toml";

  @Test
  void salvageSunderCarriesThreeStatsAndTheArmorBank() throws IOException {
    String table = table("[mutated.signature.axes.crafting.first]");

    assertThat(table).contains("name = \"Salvage Sunder\"").contains("adds armor to you").contains("lore1 = \"Armor per stack\"")
        .contains("lore2 = \"Most armor\"").contains("lore3 = \"Chance per capped hit\"");
  }

  @Test
  void spareHatchetsNamesTheThrowInputAndBothStats() throws IOException {
    String table = table("[mutated.signature.axes.crafting.second]");

    assertThat(table).contains("name = \"Spare Hatchets\"").contains("usage = ").contains("lore1 = \"Spare damage share\"")
        .contains("lore2 = \"Spares in the air\"");
  }

  @Test
  void honedBitNamesTheHoneGestureAndTheMark() throws IOException {
    String table = table("[mutated.signature.axes.crafting.third]");

    assertThat(table).contains("name = \"Honed Bit\"").contains("usage = ").contains("lore1 = \"Honed swings\"")
        .contains("lore2 = \"Extra damage\"").contains("mark = \"Honed\"");
  }

  @Test
  void theOldAbilitiesAreGone() throws IOException {
    assertThat(read()).doesNotContain("Mill Cut").doesNotContain("Tinkered Edge");
  }

  private static String table(String header) throws IOException {
    String all = read();
    int from = all.indexOf(header);
    assertThat(from).isNotNegative();
    int to = all.indexOf("\n[", from + header.length());
    return all.substring(from, to < 0 ? all.length() : to);
  }

  private static String read() throws IOException {
    try (InputStream in = AxesCraftingTextTest.class.getClassLoader().getResourceAsStream(PAIRS)) {
      assertThat(in).isNotNull();
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
