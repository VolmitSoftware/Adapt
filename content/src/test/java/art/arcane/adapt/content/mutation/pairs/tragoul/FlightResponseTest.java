package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Agility, first ability: Flight Response fills Armor-Up after a heavy hit. */
class FlightResponseTest {
  @TempDir
  Path data;

  private ThornsHitsBench hits;

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillAgility.class, "agility");
  }

  @AfterEach
  void stop() {
    hits.close();
  }

  @Test
  void aHeavyHitFillsArmorUpHalfway() {
    hits.learn(AbilitySlot.FIRST, 1);
    double before = hits.bench.player.attributeValue(Attributes.ARMOR);
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struckFlat(attacker, 6D);

    assertThat(hits.bench.player.attributeValue(Attributes.ARMOR) - before).isEqualTo(3.75D);
    assertThat(hits.cued()).isTrue();
  }

  @Test
  void theTopLevelFillsArmorUpCompletely() {
    hits.learn(AbilitySlot.FIRST, 3);
    double before = hits.bench.player.attributeValue(Attributes.ARMOR);

    hits.struckFlat(hits.zombie(2.5D), 6D);

    assertThat(hits.bench.player.attributeValue(Attributes.ARMOR) - before).isEqualTo(7.5D);
  }

  @Test
  void aLightHitFillsNothing() {
    hits.learn(AbilitySlot.FIRST, 3);
    double before = hits.bench.player.attributeValue(Attributes.ARMOR);

    hits.struckFlat(hits.zombie(2.5D), 2D);

    assertThat(hits.bench.player.attributeValue(Attributes.ARMOR)).isEqualTo(before);
  }
}
