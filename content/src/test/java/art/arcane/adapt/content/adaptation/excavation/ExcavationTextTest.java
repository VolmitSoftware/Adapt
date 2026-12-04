package art.arcane.adapt.content.adaptation.excavation;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Excavation text names the item, gesture and window each adaptation actually checks. */
class ExcavationTextTest {
  private static final String PAIRS = "adapt/lang/pairs/excavation/en_US.toml";
  private static final String ROOT = "adapt/lang/en_US.toml";

  @Test
  void spelunkerAsksForAnOreBlock() throws IOException {
    assertThat(value(ROOT, "[excavation.spelunker]", "usage"))
        .isEqualTo("Hold an ore block (mined with Silk Touch) in your off hand and glow berries in your main hand, then sneak.");
  }

  @Test
  void landshaperSaysEveryDigCarvesAPlane() throws IOException {
    assertThat(value(ROOT, "[upgrade.excavation.landshaper]", "usage"))
        .startsWith("Every shovel dig of soft ground carves a plane; sneak while digging to sink a shaft instead");
  }

  @Test
  void foundationPourNamesWhatItNeeds() throws IOException {
    assertThat(value(ROOT, "[mutated.signature.excavation.architect.first]", "usage"))
        .isEqualTo("Left-click with Grading Stakes, a drafted Chalk Wand and a shovel on your hotbar and the block in your off hand");
  }

  @Test
  void groundListenerFiresOnAnyShovelDig() throws IOException {
    assertThat(value(PAIRS, sectionOf(PAIRS, "name = \"Ground Listener\""), "description"))
        .doesNotContain("Seismic Ping").startsWith("Shovel digs");
  }

  @Test
  void luckySieveTakesAnyPotion() throws IOException {
    assertThat(value(PAIRS, sectionOf(PAIRS, "name = \"Lucky Sieve\""), "description")).doesNotContain("you brewed");
  }

  @Test
  void buriedCurseNamesTheDigWindow() throws IOException {
    assertThat(value(PAIRS, sectionOf(PAIRS, "name = \"Buried Curse\""), "usage")).contains("with a shovel in the last 2 minutes");
  }

  @Test
  void clodHurlerSaysNaturalGround() throws IOException {
    assertThat(value(ROOT, "[excavation.clod_hurler]", "usage")).contains("natural soft ground");
  }

  @Test
  void dropToInventoryHasItsOwnShovelDescription() throws IOException {
    assertThat(value(ROOT, "[excavation.drop_to_inventory]", "description")).contains("with a shovel");
  }

  private static String sectionOf(String resource, String nameLine) throws IOException {
    List<String> lines = lines(resource);
    int at = lines.indexOf(nameLine);
    assertThat(at).as(nameLine).isPositive();
    return lines.get(at - 1);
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
    try (InputStream in = ExcavationTextTest.class.getClassLoader().getResourceAsStream(resource)) {
      assertThat(in).as(resource).isNotNull();
      return List.of(new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n"));
    }
  }
}
