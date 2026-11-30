package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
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

/** Axes leading Brewing, third ability: Sundered Brew wears down a Sundered target's good effects. */
class SunderedBrewTest {
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id STRENGTH = Id.minecraft("strength");

  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillBrewing.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    axes.bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    axes.bench.platform.host().effect(STRENGTH, EffectCategory.BENEFICIAL, false);
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    zombie.addEffect(EffectInstance.of(SPEED, 400, 0));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aHitOnASunderedTargetCutsItsBuffs() {
    axes.bench.ability("axes", "brewing", AbilitySlot.THIRD, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    hit(2);

    assertThat(zombie.effect(SPEED).durationTicks()).isEqualTo(360);
  }

  @Test
  void aHitAtFullStacksClearsTheLongestBuffFromTheSecondLevel() {
    axes.bench.ability("axes", "brewing", AbilitySlot.THIRD, 2);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    zombie.addEffect(EffectInstance.of(STRENGTH, 100, 0));

    hit(AxesKit.sunderCap(axes.bench.player) + 1);

    assertThat(zombie.hasEffect(SPEED)).isFalse();
    assertThat(zombie.hasEffect(STRENGTH)).isTrue();
  }

  @Test
  void anUnsunderedTargetKeepsItsBuffs() {
    axes.bench.ability("axes", "brewing", AbilitySlot.THIRD, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    hit(1);

    assertThat(zombie.effect(SPEED).durationTicks()).isEqualTo(400);
  }

  private void hit(int times) {
    for (int i = 0; i < times; i++) {
      axes.bench.kit.hit(axes.bench.player, zombie, 1D, false);
    }
  }
}
