package art.arcane.adapt.content.mutation.pairs.agility;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The lang tables of the three Agility and Golemancy abilities carry the new names and one lore line per shown stat. */
class AgilityGolemancyTextTest {
  @Test
  void eachAbilityHasItsNameUsageAndOneLoreLinePerStat() throws IOException {
    List<String> lines = lines();
    assertThat(section(lines, "first")).contains("name = \"Rally Charge\"", "usage", "lore1", "lore2", "lore3").doesNotContain("lore4");
    assertThat(section(lines, "second")).contains("name = \"Iron Exchange\"", "usage", "lore1", "lore2", "lore3").doesNotContain("lore4");
    assertThat(section(lines, "third")).contains("name = \"Iron Stampede\"", "usage", "lore1", "lore2", "lore3").doesNotContain("lore4");
  }

  @Test
  void theReplacedNamesAreGone() throws IOException {
    assertThat(String.join("\n", lines())).doesNotContain("Iron Springboard", "Fall Back", "Golem Catch");
  }

  @Test
  void noAbilityTextUsesADash() throws IOException {
    for (String slot : List.of("first", "second", "third")) {
      assertThat(section(lines(), slot)).doesNotContain("—", "–");
    }
  }

  private static String section(List<String> lines, String slot) {
    String header = "[mutated.signature.agility.golemancy." + slot + "]";
    List<String> body = new ArrayList<>();
    int at = lines.indexOf(header);
    assertThat(at).as(header).isNotNegative();
    for (int index = at + 1; index < lines.size() && !lines.get(index).startsWith("["); index++) {
      body.add(lines.get(index));
    }
    return String.join("\n", body);
  }

  private static List<String> lines() throws IOException {
    try (InputStream in = AgilityGolemancyTextTest.class.getClassLoader().getResourceAsStream("adapt/lang/pairs/agility/en_US.toml")) {
      assertThat(in).isNotNull();
      return List.of(new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n"));
    }
  }
}
