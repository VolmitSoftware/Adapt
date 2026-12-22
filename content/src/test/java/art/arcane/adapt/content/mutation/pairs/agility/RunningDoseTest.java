package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.brewing.BrewHookKit;
import art.arcane.adapt.content.adaptation.brewing.PotionOrigin;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Brewing, first ability: Running Dose holds potion effects back while you run. */
class RunningDoseTest {
  private static final Id SPEED = BrewHookKit.SPEED;
  private static final Id STRENGTH = BrewHookKit.STRENGTH;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillBrewing.class));
    BrewHookKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSprintPassGivesBackHalfASecondOfAPotionEffectAtLevelOne() {
    learn(1);
    potion(SPEED, 600);
    run();

    pass();

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(610);
  }

  @Test
  void theLevelScalesHowMuchIsGivenBack() {
    learn(3);
    potion(SPEED, 600);
    run();

    pass();

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(616);
  }

  @Test
  void aSlideHoldsTheEffectToo() {
    learn(1);
    potion(SPEED, 600);
    bench.player.setOnGround(true);
    AgilityParents.learn(bench, "agility", art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream.class, 1);
    AgilityParents.slide(bench);
    bench.player.setSprinting(false);

    pass();

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(610);
  }

  @Test
  void anEffectThatDidNotComeFromAPotionDecaysNormally() {
    learn(3);
    bench.player.addEffect(EffectInstance.of(SPEED, 600, 0));
    run();

    pass();

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(600);
  }

  @Test
  void standingStillHoldsNothing() {
    learn(3);
    potion(SPEED, 600);
    bench.player.setSprinting(false);
    bench.player.setOnGround(true);

    pass();

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(600);
  }

  @Test
  void sprintingThroughTheAirHoldsNothing() {
    learn(3);
    potion(SPEED, 600);
    run();
    bench.player.setOnGround(false);

    pass();

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(600);
  }

  @Test
  void everyPotionEffectIsHeldAndNeverRaisedInLevel() {
    learn(1);
    potion(SPEED, 600);
    potion(STRENGTH, 300);
    run();

    pass();

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(610);
    assertThat(bench.player.effect(STRENGTH).durationTicks()).isEqualTo(310);
    assertThat(bench.player.effect(SPEED).amplifier()).isZero();
  }

  @Test
  void drinkingAPotionWhileSprintingDoesNotEndTheSprint() {
    learn(1);
    run();
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.of("potion"), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    bench.player.setSprinting(false);

    bench.adapt.post(new PlayerItemConsumeEvent(bench.player, FakeItem.of("potion"), Hand.MAIN_HAND, null));
    bench.advance(1);

    assertThat(bench.player.isSprinting()).isTrue();
  }

  private void potion(Id effect, int ticks) {
    bench.player.addEffect(EffectInstance.of(effect, ticks, 0));
    PotionOrigin.mark(bench.player, effect);
  }

  private void run() {
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
  }

  private void pass() {
    bench.handler("agility", "brewing", AbilitySlot.FIRST, RunningDose.class).onTick();
    bench.advance(1);
  }

  private void learn(int level) {
    bench.ability("agility", "brewing", AbilitySlot.FIRST, level);
  }
}
