package art.arcane.adapt.content.mutation.pairs.axes;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/** The Axes and Golemancy lang tables name the three abilities and carry the lines their code reads. */
class AxesGolemancyTextTest {
  private static final String PAIRS = "adapt/lang/pairs/axes/en_US.toml";

  @Test
  void ironEchoSlamNamesTheThrowAndThreeStats() throws IOException {
    String table = table("[mutated.signature.axes.golemancy.first]");

    assertThat(table).contains("name = \"Iron Echo Slam\"").contains("usage = ").contains("lore1 = \"Golems that answer\"")
        .contains("lore2 = \"Slam damage\"").contains("lore3 = \"Slam radius\"");
  }

  @Test
  void ironbarkBondCarriesTheShareAndTheHeal() throws IOException {
    String table = table("[mutated.signature.axes.golemancy.second]");

    assertThat(table).contains("name = \"Ironbark Bond\"").contains("lore1 = \"Share of each hit moved\"")
        .contains("lore2 = \"Health healed per kill\"");
  }

  @Test
  void carpentersMendNamesTheSwingAndTheSpacing() throws IOException {
    String table = table("[mutated.signature.axes.golemancy.third]");

    assertThat(table).contains("name = \"Carpenter's Mend\"").contains("usage = ").contains("lore1 = \"Health mended\"")
        .contains("lore2 = \"Time between mends\"");
  }

  @Test
  void theOldAbilitiesAreGone() throws IOException {
    assertThat(read()).doesNotContain("Overflow Cart").doesNotContain("Bark Plating");
  }

  private static String table(String header) throws IOException {
    String all = read();
    int from = all.indexOf(header);
    assertThat(from).isNotNegative();
    int to = all.indexOf("\n[", from + header.length());
    return all.substring(from, to < 0 ? all.length() : to);
  }

  private static String read() throws IOException {
    try (InputStream in = AxesGolemancyTextTest.class.getClassLoader().getResourceAsStream(PAIRS)) {
      assertThat(in).isNotNull();
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
