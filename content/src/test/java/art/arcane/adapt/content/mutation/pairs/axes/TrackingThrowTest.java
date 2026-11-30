package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterPredatorFocus;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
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

/** Axes leading Hunter, first ability: Tracking Throw readies a focused follow-up hit. */
class TrackingThrowTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillHunter.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void theHitAfterAThrowLandsWithHalfARampAtTheFirstLevel() {
    axes.bench.ability("axes", "hunter", AbilitySlot.FIRST, 1);
    HunterPredatorFocus focus = axes.learn("hunter", HunterPredatorFocus.ID, HunterPredatorFocus.class, 1);
    double base = swing().damage();

    axes.land(axes.thrown("iron_axe"), zombie);
    assertThat(axes.bench.player.heardSounds()).isNotEmpty();
    double focused = swing().damage();

    double stacks = focus.getRampCap(1) * 0.5D;
    assertThat(focused / base).isGreaterThan(1D + (stacks * 0.07D) - 0.01D);
  }

  @Test
  void theTopLevelGivesTheFullRampOnlyOnce() {
    axes.bench.ability("axes", "hunter", AbilitySlot.FIRST, 3);
    HunterPredatorFocus focus = axes.learn("hunter", HunterPredatorFocus.ID, HunterPredatorFocus.class, 1);
    double base = swing().damage();

    axes.land(axes.thrown("iron_axe"), zombie);
    double focused = swing().damage();
    double after = swing().damage();

    assertThat(focused / base).isGreaterThan(1D + (focus.getRampCap(1) * 0.07D) - 0.01D);
    assertThat(after).isLessThan(focused);
  }

  @Test
  void withoutTheAbilityAThrowReadiesNothing() {
    axes.bench.kit.mutate("axes", "hunter");
    axes.learn("hunter", HunterPredatorFocus.ID, HunterPredatorFocus.class, 1);
    double base = swing().damage();

    axes.land(axes.thrown("iron_axe"), zombie);

    assertThat(swing().damage()).isLessThan(base * 1.2D);
  }

  private EntityDamageByEntityEvent swing() {
    return axes.bench.kit.hit(axes.bench.player, zombie, 4D, false);
  }
}
