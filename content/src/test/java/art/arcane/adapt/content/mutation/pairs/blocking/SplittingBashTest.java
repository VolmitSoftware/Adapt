package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Axes, second ability: Splitting Bash carries an axe bash into the creatures beside the target. */
class SplittingBashTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "axes", SkillAxes.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void anAxeBashHitsTheCreaturesInTheCone() {
    shield.ability(AbilitySlot.SECOND, 1, SplittingBash.class);
    shield.bench.player.holding(FakeItem.tool("iron_axe", 250));
    FakeLiving target = shield.zombie(0.5D, 2D);
    FakeLiving beside = shield.zombie(1.2D, 2.6D);

    double bash = shield.bash(target, 5D).damage();

    assertThat(beside.damageTaken()).isCloseTo(bash * 0.4D, within(0.001D));
  }

  @Test
  void theTopLevelReachesFourOthersAndNoMore() {
    shield.ability(AbilitySlot.SECOND, 3, SplittingBash.class);
    shield.bench.player.holding(FakeItem.tool("iron_axe", 250));
    FakeLiving target = shield.zombie(0.5D, 2D);
    FakeLiving[] others = new FakeLiving[6];
    for (int index = 0; index < others.length; index++) {
      others[index] = shield.zombie(-0.5D + (index * 0.4D), 2.8D);
    }

    shield.bash(target, 5D);

    int struck = 0;
    for (FakeLiving other : others) {
      struck += other.damageTaken() > 0D ? 1 : 0;
    }
    assertThat(struck).isEqualTo(4);
  }

  @Test
  void aBashWithoutAnAxeStaysOnItsTarget() {
    shield.ability(AbilitySlot.SECOND, 3, SplittingBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);
    FakeLiving beside = shield.zombie(1.2D, 2.6D);

    shield.bash(target, 5D);

    assertThat(beside.damageTaken()).isZero();
  }
}
