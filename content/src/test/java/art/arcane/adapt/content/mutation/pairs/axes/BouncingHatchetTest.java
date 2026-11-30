package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Kinetics, first ability: Bouncing Hatchet rebounds off a block into the nearest creature. */
class BouncingHatchetTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aBlockHitBouncesIntoTheNearestMobAndThrowsIt() {
    axes.bench.ability("axes", "kinetics", AbilitySlot.FIRST, 1);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 10.5D);

    axes.land(axes.stamped(8D), axes.bench.world.blockAt(0, 62, 9));

    assertThat(zombie.damageTaken()).isEqualTo(4.5D);
    assertThat(zombie.velocity().z()).isPositive();
  }

  @Test
  void aFarMobIsFoundOnlyAtTheTopLevel() {
    axes.bench.ability("axes", "kinetics", AbilitySlot.FIRST, 1);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 14.5D);
    axes.land(axes.stamped(8D), axes.bench.world.blockAt(0, 62, 9));
    assertThat(zombie.damageTaken()).isZero();

    axes.bench.kit.learn("axes", "kinetics", AbilitySlot.FIRST, 3);
    axes.land(axes.stamped(8D), axes.bench.world.blockAt(0, 62, 9));
    assertThat(zombie.damageTaken()).isPositive();
  }

  @Test
  void withoutTheAbilityTheAxeDoesNotBounce() {
    axes.bench.kit.mutate("axes", "kinetics");
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 10.5D);

    axes.land(axes.stamped(8D), axes.bench.world.blockAt(0, 62, 9));

    assertThat(zombie.damageTaken()).isZero();
  }
}
