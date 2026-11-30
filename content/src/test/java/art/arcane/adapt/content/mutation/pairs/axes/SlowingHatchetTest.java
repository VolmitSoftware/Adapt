package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Chronos, second ability: Slowing Hatchet stacks slowness and roots on a second throw. */
class SlowingHatchetTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillChronos.class));
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 6.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void oneThrowSlowsAndASecondRoots() {
    axes.bench.ability("axes", "chronos", AbilitySlot.SECOND, 1);

    axes.land(axes.thrown("iron_axe"), zombie);
    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(1);
    axes.land(axes.thrown("iron_axe"), zombie);

    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(6);
  }

  @Test
  void theTopLevelRootsInOneThrow() {
    axes.bench.ability("axes", "chronos", AbilitySlot.SECOND, 3);

    axes.land(axes.thrown("iron_axe"), zombie);

    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(6);
  }

  @Test
  void withoutTheAbilityAThrowSlowsNothing() {
    axes.bench.kit.mutate("axes", "chronos");

    axes.land(axes.thrown("iron_axe"), zombie);

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }
}
