package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillUnarmed;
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

class ClodComboTest {
  private static final double PLAIN_CLOD = 3.312D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ExcavationClodHurler hurler;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillUnarmed.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private FakeLiving learn(int level) {
    FakeLiving zombie = Ground.clods(bench, "unarmed", AbilitySlot.SECOND, level);
    hurler = Ground.find(bench, ExcavationClodHurler.class);
    if (level > 0) {
      assertThat(bench.handler("excavation", "unarmed", AbilitySlot.SECOND, ClodCombo.class)).isNotNull();
    }
    return zombie;
  }

  @Test
  void threeClodsBuildThreeStacksThatTheFirstPunchCashesIn() {
    FakeLiving zombie = learn(1);

    Ground.clodAt(bench, zombie, "dirt");
    Ground.clodAt(bench, zombie, "dirt");
    Ground.clodAt(bench, zombie, "dirt");
    bench.player.holding(FakeItem.empty());
    double first = bench.kit.hit(bench.player, zombie, 1D, false).damage();
    double second = bench.kit.hit(bench.player, zombie, 1D, false).damage();

    assertThat(first).isEqualTo(4D);
    assertThat(second).isEqualTo(1D);
  }

  @Test
  void aPunchWithAToolCashesNothing() {
    FakeLiving zombie = learn(3);

    Ground.clodAt(bench, zombie, "dirt");

    assertThat(bench.kit.hit(bench.player, zombie, 1D, false).damage()).isEqualTo(1D);
  }

  @Test
  void withoutTheAbilityThePunchIsPlain() {
    FakeLiving zombie = learn(0);

    Ground.clodAt(bench, zombie, "dirt");
    bench.player.holding(FakeItem.empty());

    assertThat(bench.kit.hit(bench.player, zombie, 1D, false).damage()).isEqualTo(1D);
  }
}
