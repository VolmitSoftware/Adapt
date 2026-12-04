package art.arcane.adapt.content.mutation.pairs.excavation;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The shaft abilities fire from Landshaper's sneaking dig, so their text names Landshaper, never Burrow's gesture. */
class ShaftTextTest {
  private static final List<String> SHAFT_SLOTS = List.of("architect.second", "stealth.first", "agility.first",
      "pickaxe.third", "blocking.third", "nether.second", "ranged.third", "seaborne.third", "axes.second",
      "discovery.third", "rift.first");

  @Test
  void everyShaftAbilityNamesLandshaperInsteadOfBurrow() throws IOException {
    List<String> lines = lines();
    for (String slot : SHAFT_SLOTS) {
      String text = String.join("\n", section(lines, "[mutated.signature.excavation." + slot + "]"));
      assertThat(text).as(slot).contains("Landshaper").doesNotContain("Burrow shaft", "when you Burrow", "with Burrow",
          "Burrow digs", "Burrow keeps", "Burrow under", "Burrow beside", "Burrow near", "Burrow with", "Burrowing");
    }
  }

  @Test
  void groundHeaveSaysToLookStraightDownWithAShovel() throws IOException {
    String text = String.join("\n", section(lines(), "[mutated.signature.excavation.agility.third]"));

    assertThat(text).contains("usage = \"Sneak, look straight down and right-click the ground under you with a shovel\"");
  }

  private static List<String> section(List<String> lines, String header) {
    List<String> body = new ArrayList<>();
    int at = lines.indexOf(header);
    assertThat(at).as(header).isNotNegative();
    for (int index = at + 1; index < lines.size() && !lines.get(index).startsWith("["); index++) {
      if (lines.get(index).startsWith("name =")) {
        continue;
      }
      body.add(lines.get(index));
    }
    return body;
  }

  private static List<String> lines() throws IOException {
    try (InputStream in = ShaftTextTest.class.getClassLoader().getResourceAsStream("adapt/lang/pairs/excavation/en_US.toml")) {
      assertThat(in).isNotNull();
      return List.of(new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n"));
    }
  }
}
