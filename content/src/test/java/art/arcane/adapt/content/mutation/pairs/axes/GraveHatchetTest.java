package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Trag'Oul, second ability: Grave Hatchet bounces a killing throw into the next hostile. */
class GraveHatchetTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving victim;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillTragOul.class));
    victim = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 6.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aKillingThrowBouncesIntoTheNextHostile() {
    axes.bench.ability("axes", "tragoul", AbilitySlot.SECOND, 1);
    FakeLiving next = MutationKit.zombie(axes.bench.world, 3.5D, 61D, 6.5D);

    axes.land(axes.thrown("iron_axe"), victim);
    axes.kill(victim);

    assertThat(next.damageTaken()).isEqualTo(4.5D);
  }

  @Test
  void theTopLevelChainsThroughAKill() {
    axes.bench.ability("axes", "tragoul", AbilitySlot.SECOND, 3);
    FakeLiving weak = MutationKit.zombie(axes.bench.world, 3.5D, 61D, 6.5D);
    weak.setHealth(2D);
    FakeLiving last = MutationKit.zombie(axes.bench.world, 9.5D, 61D, 6.5D);

    axes.land(axes.thrown("iron_axe"), victim);
    axes.kill(victim);

    assertThat(last.damageTaken()).isEqualTo(4.5D);
  }

  @Test
  void aThrowThatDoesNotKillDoesNotBounce() {
    axes.bench.ability("axes", "tragoul", AbilitySlot.SECOND, 3);
    FakeLiving next = MutationKit.zombie(axes.bench.world, 3.5D, 61D, 6.5D);

    axes.land(axes.thrown("iron_axe"), victim);

    assertThat(next.damageTaken()).isZero();
  }
}
