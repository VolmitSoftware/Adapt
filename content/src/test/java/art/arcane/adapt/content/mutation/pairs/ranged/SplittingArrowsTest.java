package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Axes, first ability: Splitting Arrows strip armor and disable raised shields. */
class SplittingArrowsTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillAxes.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    zombie.setAttributeBase(Attributes.ARMOR, 10D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void eachArrowStripsALayerUpToHalfOfSundersCapAtTheFirstLevel() {
    bench.ability("ranged", "axes", AbilitySlot.FIRST, 1);

    for (int i = 0; i < 4; i++) {
      archery.hit(archery.loose(), zombie, 2D);
    }

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isEqualTo(8D);
  }

  @Test
  void theTopLevelReachesSundersFullCap() {
    bench.ability("ranged", "axes", AbilitySlot.FIRST, 3);

    for (int i = 0; i < 6; i++) {
      archery.hit(archery.loose(), zombie, 2D);
    }

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isEqualTo(6D);
  }

  @Test
  void anUnlearnedArcherStripsNothing() {
    bench.kit.mutate("ranged", "axes");

    archery.hit(archery.loose(), zombie, 2D);

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isEqualTo(10D);
  }
}
