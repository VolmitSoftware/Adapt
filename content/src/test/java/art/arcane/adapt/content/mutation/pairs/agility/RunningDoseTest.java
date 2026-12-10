package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillBrewing;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Brewing, first ability: Running Dose stretches a potion drunk at top speed. */
class RunningDoseTest {
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id JUMP_BOOST = Id.minecraft("jump_boost");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillBrewing.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPotionDrunkAtTopSpeedLastsLonger() {
    learn(1);
    AgilityParents.topSpeed(bench);

    drink();

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(240);
    assertThat(bench.player.isSprinting()).isTrue();
  }

  @Test
  void aPotionStartedAtTopSpeedLastsLongerAfterTheDrinkEndsTheRun() {
    learn(1);
    AgilityParents.topSpeed(bench);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.of("potion"), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    bench.player.setSprinting(false);
    bench.adapt.post(new PlayerToggleSprintEvent(bench.player, false));
    AgilityParents.move(bench);

    bench.adapt.post(new PlayerItemConsumeEvent(bench.player, FakeItem.of("potion"), Hand.MAIN_HAND, null));
    bench.player.addEffect(EffectInstance.of(SPEED, 200, 0));
    bench.advance(1);

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(240);
  }

  @Test
  void aBankedLeapingChargeIsAddedOnTheNextTakeOff() {
    learn(2);
    Skyrunner sky = AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
    AgilityParents.move(bench);
    bench.player.addEffect(EffectInstance.of(JUMP_BOOST, 200, 0));

    drink();
    bench.player.setOnGround(false);
    AgilityParents.move(bench);

    assertThat(sky.charges.get(bench.player.uuid())).isEqualTo(sky.getMidAirCharges(1) + 1);
  }

  @Test
  void aPotionDrunkWalkingIsPlain() {
    learn(3);

    drink();

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(200);
  }

  /** Starts drinking, which drops the client's sprint, and finishes the potion. */
  private void drink() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.of("potion"), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    bench.player.setSprinting(false);
    bench.adapt.post(new PlayerItemConsumeEvent(bench.player, FakeItem.of("potion"), Hand.MAIN_HAND, null));
    bench.player.addEffect(EffectInstance.of(SPEED, 200, 0));
    bench.advance(1);
  }

  private void learn(int level) {
    bench.ability("agility", "brewing", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
