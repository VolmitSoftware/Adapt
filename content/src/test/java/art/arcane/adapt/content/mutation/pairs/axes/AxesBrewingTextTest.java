package art.arcane.adapt.content.mutation.pairs.axes;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The Axes and Brewing lang tables name the new abilities and carry the lines their code reads. */
class AxesBrewingTextTest {
  private static final String PAIRS = "adapt/lang/pairs/axes/en_US.toml";

  @Test
  void steepedEdgeNamesTheCoatGestureAndBothStats() throws IOException {
    String table = table("[mutated.signature.axes.brewing.first]");

    assertThat(table).contains("name = \"Steeped Edge\"").contains("usage = ").contains("lore1 = ").contains("lore2 = ")
        .contains("mark = \"Coated, {swings} swings\"");
  }

  @Test
  void drawnVenomCarriesTwoStatsAndTheCoatMark() throws IOException {
    String table = table("[mutated.signature.axes.brewing.second]");

    assertThat(table).contains("name = \"Drawn Venom\"").contains("lore1 = \"Swings per coat\"")
        .contains("lore2 = \"Effect seconds per hit\"").contains("mark = ");
  }

  @Test
  void sunderedBrewKeepsOnlyTheStatItStillShows() throws IOException {
    String table = table("[mutated.signature.axes.brewing.third]");

    assertThat(table).contains("lore1 = \"Buff time cut per hit\"").doesNotContain("lore2");
  }

  @Test
  void theOldAbilitiesAreGone() throws IOException {
    String all = read();

    assertThat(all).doesNotContain("Flask Axe").doesNotContain("Sap Bottling").doesNotContain("Bottled Absorption");
  }

  private static String table(String header) throws IOException {
    String all = read();
    int from = all.indexOf(header);
    assertThat(from).isNotNegative();
    int to = all.indexOf("\n[", from + header.length());
    return all.substring(from, to < 0 ? all.length() : to);
  }

  private static String read() throws IOException {
    try (InputStream in = AxesBrewingTextTest.class.getClassLoader().getResourceAsStream(PAIRS)) {
      assertThat(in).isNotNull();
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
