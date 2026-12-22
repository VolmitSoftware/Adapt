package art.arcane.adapt.content.mutation.pairs.swords;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/** The Swords and Discovery lang tables name the three abilities and carry exactly the lore lines their code reads. */
class SwordsDiscoveryTextTest {
  private static final String PAIRS = "adapt/lang/pairs/swords/en_US.toml";

  @Test
  void learnedWeaknessCarriesTheKillCountAndTheArmorShare() throws IOException {
    String table = table("[mutated.signature.swords.discovery.first]");

    assertThat(table).contains("name = \"Learned Weakness\"").contains("lore1 = \"Kills of a species before it is known\"")
        .contains("lore2 = \"Armor ignored on known species\"").doesNotContain("lore3").doesNotContain("usage");
  }

  @Test
  void delverCarriesTheDamageAndTheGuard() throws IOException {
    String table = table("[mutated.signature.swords.discovery.second]");

    assertThat(table).contains("name = \"Delver\"").contains("lore1 = \"Sword damage added\"")
        .contains("lore2 = \"Damage taken from creatures removed\"").doesNotContain("lore3").doesNotContain("usage");
  }

  @Test
  void duelNotesCarriesSixStats() throws IOException {
    String table = table("[mutated.signature.swords.discovery.third]");

    assertThat(table).contains("name = \"Duel Notes\"").contains("lore1 = \"Hits in a row to expose\"")
        .contains("lore2 = \"Others of its kind exposed\"").contains("lore3 = \"Range in blocks\"")
        .contains("lore4 = \"Exposed for\"").contains("lore5 = \"Extra damage taken\"")
        .contains("lore6 = \"Extra damage taken by players\"").doesNotContain("lore7");
  }

  @Test
  void theOldAbilitiesAreGone() throws IOException {
    assertThat(read()).doesNotContain("Storied Blade").doesNotContain("Ruin Whetstone");
  }

  private static String table(String header) throws IOException {
    String all = read();
    int from = all.indexOf(header);
    assertThat(from).isNotNegative();
    int to = all.indexOf("\n[", from + header.length());
    return all.substring(from, to < 0 ? all.length() : to);
  }

  private static String read() throws IOException {
    try (InputStream in = SwordsDiscoveryTextTest.class.getClassLoader().getResourceAsStream(PAIRS)) {
      assertThat(in).isNotNull();
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
