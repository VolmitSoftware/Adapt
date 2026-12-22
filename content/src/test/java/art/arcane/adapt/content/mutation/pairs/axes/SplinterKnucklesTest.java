package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillUnarmed;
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

/** Axes leading Unarmed, third ability: Splinter Knuckles adds fist damage per Sunder stack on the target. */
class SplinterKnucklesTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillUnarmed.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void eachSunderStackAddsAPointAtTheFirstLevel() {
    learn(1);
    int stacks = sunder(3);
    axes.bench.player.holding(FakeItem.empty());

    double punch = punch();

    assertThat(stacks).isEqualTo(3);
    assertThat(punch).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void theTopLevelAddsTwoPointsPerStack() {
    learn(3);
    int stacks = sunder(2);
    axes.bench.player.holding(FakeItem.empty());

    assertThat(punch()).isCloseTo(1D + 2D * stacks, within(1.0E-9D));
  }

  @Test
  void aPunchOnATargetWithNoSunderAddsNothing() {
    learn(3);
    axes.bench.player.holding(FakeItem.empty());

    assertThat(punch()).isEqualTo(1D);
  }

  @Test
  void anAxeHitGetsNoFistBonus() {
    learn(3);
    sunder(3);

    assertThat(punch()).isEqualTo(1D);
  }

  @Test
  void barkHideStacksNoLongerAddFistDamage() {
    learn(3);
    for (int i = 0; i < 3; i++) {
      axes.chop(2, 61, 0, "oak_log");
    }
    axes.bench.player.holding(FakeItem.empty());

    assertThat(AxesKit.barkStacks(axes.bench.player)).isPositive();
    assertThat(punch()).isEqualTo(1D);
  }

  @Test
  void aBoostedPunchDrivesTheSplintersWithTheStackCount() {
    learn(1);
    sunder(3);
    axes.bench.player.holding(FakeItem.empty());
    List<AdaptEffectEvent> drives = axes.cues(AxesDeclarations.CUE_SPLINTER_DRIVE);

    punch();

    assertThat(drives).hasSize(1);
    assertThat(drives.get(0).args().integer("stacks", 0)).isEqualTo(3);
    assertThat(drives.get(0).args().has("from")).isTrue();
  }

  @Test
  void aPunchWithoutSunderDrivesNothing() {
    learn(3);
    axes.bench.player.holding(FakeItem.empty());
    List<AdaptEffectEvent> drives = axes.cues(AxesDeclarations.CUE_SPLINTER_DRIVE);

    punch();

    assertThat(drives).isEmpty();
  }

  private void learn(int level) {
    axes.bench.ability("axes", "unarmed", AbilitySlot.THIRD, level);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
  }

  /** Axe hits on the zombie until it carries {@code stacks} Sunder stacks; the stacks it carries. */
  private int sunder(int stacks) {
    for (int i = 0; i < stacks; i++) {
      axes.bench.kit.hit(axes.bench.player, zombie, 1D, false);
    }
    return AxesKit.sunderStacks(axes.bench.player, zombie);
  }

  private double punch() {
    return axes.bench.kit.hit(axes.bench.player, zombie, 1D, false).damage();
  }
}
