package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Axes, first ability: Wounded Swing widens Cleave while you are hurt. */
class WoundedSwingTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private FakeLiving primary;
  private FakeLiving beside;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "axes", SkillAxes.class);
    hunter.bench.player.holding(FakeItem.tool("diamond_axe", 1500));
    primary = hunter.zombie(0.5D, 2.0D);
    beside = hunter.zombie(2.5D, 0.8D);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aHurtSwingReachesAMobOutsideTheCleaveCone() {
    hunter.learn(AbilitySlot.FIRST, 3);
    hunter.bench.upgrade("axes", SunderingCleave.class, 1);
    hunter.bench.player.setHealth(2D);

    hunter.hit(primary, 6D);
    hunter.bench.advance(2);

    assertThat(beside.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void atFullHealthTheConeStaysAsSunderingCleaveMadeIt() {
    hunter.learn(AbilitySlot.FIRST, 3);
    hunter.bench.upgrade("axes", SunderingCleave.class, 1);

    hunter.hit(primary, 6D);
    hunter.bench.advance(2);

    assertThat(beside.damageTaken()).isZero();
  }

  @Test
  void withoutSunderingCleaveNothingWidens() {
    hunter.learn(AbilitySlot.FIRST, 3);
    hunter.bench.player.setHealth(2D);

    hunter.hit(primary, 6D);
    hunter.bench.advance(2);

    assertThat(beside.damageTaken()).isZero();
  }
}
