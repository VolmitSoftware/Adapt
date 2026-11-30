package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Axes leading Trag'Oul, first ability: Blood Cleave heals per cleaved mob and lances from cleave kills. */
class BloodCleaveTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving primary;
  private FakeLiving side;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillTragOul.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    axes.bench.player.setHealth(10D);
    primary = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    side = MutationKit.zombie(axes.bench.world, 1.2D, 61D, 2.8D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void eachCleavedMobHealsYou() {
    axes.bench.ability("axes", "tragoul", AbilitySlot.FIRST, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    axes.bench.kit.hit(axes.bench.player, primary, 2D, false);

    assertThat(axes.bench.player.health()).isCloseTo(10.5D, within(1.0E-9D));
  }

  @Test
  void aCleaveKillLancesTheNearestEnemy() {
    axes.bench.ability("axes", "tragoul", AbilitySlot.FIRST, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    axes.bench.kit.hit(axes.bench.player, primary, 2D, false);
    axes.kill(side);

    assertThat(primary.damageTaken()).isEqualTo(4D);
  }

  @Test
  void aLoneTargetHealsNothing() {
    axes.bench.ability("axes", "tragoul", AbilitySlot.FIRST, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    side.remove();

    axes.bench.kit.hit(axes.bench.player, primary, 2D, false);

    assertThat(axes.bench.player.health()).isEqualTo(10D);
  }
}
