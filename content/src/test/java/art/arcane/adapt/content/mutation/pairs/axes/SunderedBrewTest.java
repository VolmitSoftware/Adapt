package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.AxesDeclarations;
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

/** Axes leading Brewing, third ability: Sundered Brew turns a fully Sundered target's own effects against it. */
class SunderedBrewTest {
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id STRENGTH = Id.minecraft("strength");
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id WEAKNESS = Id.minecraft("weakness");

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
    axes.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    axes.bench.platform.host().effect(SLOWNESS, EffectCategory.HARMFUL, false);
    axes.bench.platform.host().effect(WEAKNESS, EffectCategory.HARMFUL, false);
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    zombie.addEffect(EffectInstance.of(SPEED, 400, 0));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aFullyShreddedHitCutsItsBuffs() {
    axes.bench.ability("axes", "brewing", AbilitySlot.THIRD, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    hit(AxesKit.sunderCap(axes.bench.player));

    assertThat(zombie.effect(SPEED).durationTicks()).isEqualTo(340);
  }

  @Test
  void aHitBelowFullShredChangesNothing() {
    axes.bench.ability("axes", "brewing", AbilitySlot.THIRD, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    zombie.addEffect(EffectInstance.of(POISON, 200, 0));

    hit(AxesKit.sunderCap(axes.bench.player) - 1);

    assertThat(zombie.effect(SPEED).durationTicks()).isEqualTo(400);
    assertThat(zombie.effect(POISON).amplifier()).isZero();
    assertThat(zombie.effect(POISON).durationTicks()).isEqualTo(200);
  }

  @Test
  void aHarmfulEffectRisesOneLevelOnceEveryThreeSeconds() {
    axes.bench.ability("axes", "brewing", AbilitySlot.THIRD, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    zombie.addEffect(EffectInstance.of(POISON, 200, 0));

    hit(AxesKit.sunderCap(axes.bench.player));
    assertThat(zombie.effect(POISON).amplifier()).isEqualTo(1);
    assertThat(zombie.effect(POISON).durationTicks()).isEqualTo(240);

    hit(1);
    assertThat(zombie.effect(POISON).durationTicks()).isEqualTo(240);
  }

  @Test
  void theLevelNeverPassesOneOverTheOriginal() {
    axes.bench.ability("axes", "brewing", AbilitySlot.THIRD, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    axes.bench.handler("axes", "brewing", AbilitySlot.THIRD, SunderedBrew.class).getConfig().deepenIntervalMillis = 0L;
    zombie.addEffect(EffectInstance.of(POISON, 200, 0));

    hit(AxesKit.sunderCap(axes.bench.player) + 4);

    assertThat(zombie.effect(POISON).amplifier()).isEqualTo(1);
  }

  @Test
  void theTopLevelIsNeverPassed() {
    axes.bench.ability("axes", "brewing", AbilitySlot.THIRD, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    zombie.addEffect(EffectInstance.of(POISON, 200, 2));

    hit(AxesKit.sunderCap(axes.bench.player));

    assertThat(zombie.effect(POISON).amplifier()).isEqualTo(2);
  }

  @Test
  void theSecondLevelClearsTheLongestBuffAndKeepsTheRest() {
    axes.bench.ability("axes", "brewing", AbilitySlot.THIRD, 2);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    zombie.addEffect(EffectInstance.of(STRENGTH, 100, 0));

    hit(AxesKit.sunderCap(axes.bench.player));

    assertThat(zombie.hasEffect(SPEED)).isFalse();
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
    assertThat(zombie.effect(STRENGTH).durationTicks()).isEqualTo(80);
  }

  @Test
  void theThirdLevelTurnsTheClearedBuffIntoItsOppositeForFourSeconds() {
    axes.bench.ability("axes", "brewing", AbilitySlot.THIRD, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    List<AdaptEffectEvent> cues = axes.cues(AxesDeclarations.CUE_SUNDERED_BREW);

    hit(AxesKit.sunderCap(axes.bench.player));

    assertThat(zombie.hasEffect(SPEED)).isFalse();
    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(80);
    assertThat(cues).hasSize(1);
  }

  @Test
  void aBuffWithoutAnOppositeIsJustCleared() {
    axes.bench.ability("axes", "brewing", AbilitySlot.THIRD, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    Id haste = Id.minecraft("haste");
    axes.bench.platform.host().effect(haste, EffectCategory.BENEFICIAL, false);
    zombie.removeEffect(SPEED);
    zombie.addEffect(EffectInstance.of(haste, 400, 0));

    hit(AxesKit.sunderCap(axes.bench.player));

    assertThat(zombie.hasEffect(haste)).isFalse();
    assertThat(zombie.effects()).isEmpty();
  }

  private void hit(int times) {
    for (int i = 0; i < times; i++) {
      axes.bench.kit.hit(axes.bench.player, zombie, 1D, false);
    }
  }
}
