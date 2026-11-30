package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillAxes;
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

/** Axes leading Agility, third ability: Chase Down speeds you up on a well Sundered target. */
class ChaseDownTest {
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillAgility.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aHitOnAThriceSunderedMobGivesTopSpeed() {
    axes.bench.ability("axes", "agility", AbilitySlot.THIRD, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    hit(4);

    assertThat(axes.bench.player.hasEffect(SPEED)).isTrue();
    assertThat(axes.bench.player.effect(SPEED).durationTicks()).isEqualTo(60);
  }

  @Test
  void theTopLevelHoldsItFiveSeconds() {
    axes.bench.ability("axes", "agility", AbilitySlot.THIRD, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    hit(4);

    assertThat(axes.bench.player.effect(SPEED).durationTicks()).isEqualTo(100);
  }

  @Test
  void fewerStacksGiveNothing() {
    axes.bench.ability("axes", "agility", AbilitySlot.THIRD, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    hit(3);

    assertThat(axes.bench.player.hasEffect(SPEED)).isFalse();
  }

  private void hit(int times) {
    for (int i = 0; i < times; i++) {
      axes.bench.kit.hit(axes.bench.player, zombie, 1D, false);
    }
  }
}
