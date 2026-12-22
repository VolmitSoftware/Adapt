package art.arcane.adapt.content.mutation.pairs.nether;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/** The Nether and Enchanting lang tables name the three abilities and carry the stat lines their code reads. */
class NetherEnchantingTextTest {
  private static final String PAIRS = "adapt/lang/pairs/nether/en_US.toml";

  @Test
  void soulKindlingCarriesThreeStats() throws IOException {
    String table = table("[mutated.signature.nether.enchanting.first]");

    assertThat(table).contains("name = \"Soul Kindling\"").contains("lore3 = ").doesNotContain("lore4").doesNotContain("usage");
  }

  @Test
  void kindledBladeNamesTheGestureAndCarriesFourStats() throws IOException {
    String table = table("[mutated.signature.nether.enchanting.second]");

    assertThat(table).contains("name = \"Kindled Blade\"").contains("usage = \"Sneak and press swap-hands with an enchanted weapon\"")
        .contains("lore4 = ").doesNotContain("lore5");
  }

  @Test
  void soulbrandCarriesThreeStats() throws IOException {
    String table = table("[mutated.signature.nether.enchanting.third]");

    assertThat(table).contains("name = \"Soulbrand\"").contains("lore3 = ").doesNotContain("lore4");
  }

  @Test
  void theOldAbilitiesAreGone() throws IOException {
    assertThat(read()).doesNotContain("Ash Lettering").doesNotContain("Bartered Lore");
  }

  private static String table(String header) throws IOException {
    String all = read();
    int from = all.indexOf(header);
    assertThat(from).isNotNegative();
    int to = all.indexOf("\n[", from + header.length());
    return all.substring(from, to < 0 ? all.length() : to);
  }

  private static String read() throws IOException {
    try (InputStream in = NetherEnchantingTextTest.class.getClassLoader().getResourceAsStream(PAIRS)) {
      assertThat(in).isNotNull();
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
