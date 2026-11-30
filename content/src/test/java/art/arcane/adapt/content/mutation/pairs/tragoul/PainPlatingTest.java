package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAgility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Agility, third ability: Pain Plating turns reflected Thorns into armor. */
class PainPlatingTest {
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
  void reflectedThornsPlatesOnePointOfArmorEach() {
    hits.learn(AbilitySlot.THIRD, 1);
    hits.tide(1);
    double before = hits.bench.player.attributeValue(Attributes.ARMOR);

    hits.struck(hits.zombie(2.5D), 4D);

    assertThat(hits.bench.player.attributeValue(Attributes.ARMOR) - before).isEqualTo(3D);
  }

  @Test
  void theTopLevelPlatesTwoPointsEach() {
    hits.learn(AbilitySlot.THIRD, 3);
    hits.tide(1);
    double before = hits.bench.player.attributeValue(Attributes.ARMOR);

    hits.struck(hits.zombie(2.5D), 4D);

    assertThat(hits.bench.player.attributeValue(Attributes.ARMOR) - before).isEqualTo(6D);
  }

  @Test
  void withoutThornsNoArmorBuilds() {
    hits.learn(AbilitySlot.THIRD, 3);
    double before = hits.bench.player.attributeValue(Attributes.ARMOR);

    hits.struck(hits.zombie(2.5D), 4D);

    assertThat(hits.bench.player.attributeValue(Attributes.ARMOR)).isEqualTo(before);
  }
}
