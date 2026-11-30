package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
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

/** Axes leading Golemancy, first ability: Iron Echo Slam has your golems slam with your Ground Smash. */
class IronEchoSlamTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving nearGolem;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillGolemancy.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    nearGolem = MutationKit.zombie(axes.bench.world, 5.5D, 61D, 2.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void yourGolemSlamsTheMobsAroundIt() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.FIRST, 1);
    golem(5.5D, 0.5D);

    axes.smash();

    assertThat(nearGolem.damageTaken()).isPositive();
  }

  @Test
  void aGolemPastTheFirstLevelRangeStaysOut() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.FIRST, 1);
    FakeLiving far = MutationKit.zombie(axes.bench.world, 10.5D, 61D, 2.5D);
    golem(10.5D, 0.5D);

    axes.smash();

    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void aStrangersGolemDoesNotSlam() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.FIRST, 3);
    AxesMob stranger = AxesMob.animal(axes.bench.platform, Id.minecraft("iron_golem"), 5.5D, 0.5D);
    stranger.trait(EntityTrait.GOLEM);

    axes.smash();

    assertThat(nearGolem.damageTaken()).isZero();
  }

  private void golem(double x, double z) {
    AxesMob golem = AxesMob.pet(axes.bench.platform, axes.bench.player, x, z);
    golem.trait(EntityTrait.GOLEM);
  }
}
