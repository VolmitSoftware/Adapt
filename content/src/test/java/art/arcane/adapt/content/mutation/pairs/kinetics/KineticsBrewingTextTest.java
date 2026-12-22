package art.arcane.adapt.content.mutation.pairs.kinetics;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/** The Kinetics lang table names the three Brewing abilities and carries the lines their code reads. */
class KineticsBrewingTextTest {
  private static final String PAIRS = "adapt/lang/pairs/kinetics/en_US.toml";

  @Test
  void brewedImpactCarriesItsThreeStats() throws IOException {
    String table = table("[mutated.signature.kinetics.brewing.first]");

    assertThat(table).contains("name = \"Brewed Impact\"").contains("lore1 = \"Damage per effect level\"")
        .contains("lore2 = \"Most damage\"").contains("lore3 = \"Smash height per Jump Boost level\"");
  }

  @Test
  void shatteredFlaskCarriesItsThreeStats() throws IOException {
    String table = table("[mutated.signature.kinetics.brewing.second]");

    assertThat(table).contains("name = \"Shattered Flask\"").contains("lore1 = \"Largest radius\"")
        .contains("lore2 = \"Fall per extra block of radius\"").contains("lore3 = \"Cooldown\"");
  }

  @Test
  void battleBrewCarriesItsThreeStats() throws IOException {
    String table = table("[mutated.signature.kinetics.brewing.third]");

    assertThat(table).contains("name = \"Battle Brew\"").contains("lore1 = \"Most extra levels\"")
        .contains("lore2 = \"Lasts after a kill\"").contains("lore3 = \"Brew time kept to at least\"");
  }

  @Test
  void theOldAbilitiesAreGone() throws IOException {
    assertThat(read()).doesNotContain("Tipped Spear").doesNotContain("Driven In\"");
  }

  private static String table(String header) throws IOException {
    String all = read();
    int from = all.indexOf(header);
    assertThat(from).isNotNegative();
    int to = all.indexOf("\n[", from + header.length());
    return all.substring(from, to < 0 ? all.length() : to);
  }

  private static String read() throws IOException {
    try (InputStream in = KineticsBrewingTextTest.class.getClassLoader().getResourceAsStream(PAIRS)) {
      assertThat(in).isNotNull();
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
