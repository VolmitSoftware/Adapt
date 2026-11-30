package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class DirtInTheEyesTest {
  private static final double PLAIN_CLOD = 3.312D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ExcavationClodHurler hurler;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillSwords.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private FakeLiving learn(int level) {
    FakeLiving zombie = Ground.clods(bench, "swords", AbilitySlot.SECOND, level);
    hurler = Ground.find(bench, ExcavationClodHurler.class);
    if (level > 0) {
      assertThat(bench.handler("excavation", "swords", AbilitySlot.SECOND, DirtInTheEyes.class)).isNotNull();
    }
    return zombie;
  }


  @Test
  void aClodBlindsAndTheNextSwordHitIsFocused() {
    FakeLiving zombie = learn(1);

    Ground.clodAt(bench, zombie, "dirt");
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    double first = bench.kit.hit(bench.player, zombie, 4D, false).damage();
    double second = bench.kit.hit(bench.player, zombie, 4D, false).damage();

    assertThat(zombie.effect(Id.minecraft("blindness")).durationTicks()).isEqualTo(20);
    assertThat(first).isCloseTo(5.2D, within(1.0E-9D));
    assertThat(second).isEqualTo(4D);
  }

  @Test
  void theTopLevelBlindsForTwoSeconds() {
    FakeLiving zombie = learn(3);

    Ground.clodAt(bench, zombie, "dirt");

    assertThat(zombie.effect(Id.minecraft("blindness")).durationTicks()).isEqualTo(40);
  }

  @Test
  void withoutTheAbilityTheClodDoesNotBlind() {
    FakeLiving zombie = learn(0);

    Ground.clodAt(bench, zombie, "dirt");

    assertThat(zombie.effect(Id.minecraft("blindness"))).isNull();
  }
}
