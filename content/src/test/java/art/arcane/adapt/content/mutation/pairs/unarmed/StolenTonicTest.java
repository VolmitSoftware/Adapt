package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillUnarmed;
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

/** Unarmed leading Brewing, first ability: Stolen Tonic steals an effect with a Sucker Punch. */
class StolenTonicTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillBrewing.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private StolenTonic learn(int level) {
    bench.ability("unarmed", "brewing", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "brewing", AbilitySlot.FIRST, StolenTonic.class);
  }

  @Test
  void aSuckerPunchStealsTheTargetsSpeedAtTheFirstLevel() {
    learn(1);
    zombie.addEffect(EffectInstance.of(Id.minecraft("speed"), 1200, 1));
    bench.player.setSprinting(true);

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(zombie.hasEffect(Id.minecraft("speed"))).isFalse();
    assertThat(bench.player.effect(Id.minecraft("speed")).durationTicks()).isEqualTo(600);
    assertThat(bench.player.effect(Id.minecraft("speed")).amplifier()).isEqualTo(1);
  }

  @Test
  void theTopLevelTakesUpToAMinute() {
    learn(3);
    zombie.addEffect(EffectInstance.of(Id.minecraft("strength"), 2400, 0));
    bench.player.setSprinting(true);

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(bench.player.effect(Id.minecraft("strength")).durationTicks()).isEqualTo(1200);
  }

  @Test
  void aWalkingPunchStealsNothing() {
    learn(3);
    zombie.addEffect(EffectInstance.of(Id.minecraft("speed"), 1200, 0));

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(zombie.hasEffect(Id.minecraft("speed"))).isTrue();
  }

  @Test
  void aComboSlowedTargetGivesYouSpeedIForEightSeconds() {
    learn(1);
    zombie.addEffect(EffectInstance.of(Id.minecraft("slowness"), 40, 2));
    bench.player.setSprinting(true);

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isFalse();
    assertThat(bench.player.effect(Id.minecraft("speed")).durationTicks()).isEqualTo(160);
    assertThat(bench.player.effect(Id.minecraft("speed")).amplifier()).isZero();
  }

  @Test
  void theBrewedDoseIsTwentySecondsAtTheTopLevel() {
    learn(3);
    zombie.addEffect(EffectInstance.of(Id.minecraft("poison"), 60, 0));
    bench.player.setSprinting(true);

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(bench.player.effect(Id.minecraft("regeneration")).durationTicks()).isEqualTo(400);
  }

  @Test
  void miningFatigueBrewsIntoHaste() {
    learn(1);
    zombie.addEffect(EffectInstance.of(Id.minecraft("mining_fatigue"), 300, 0));
    bench.player.setSprinting(true);

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(bench.player.hasEffect(Id.minecraft("haste"))).isTrue();
  }

  @Test
  void aBuffIsPreferredOverAReagent() {
    learn(1);
    zombie.addEffect(EffectInstance.of(Id.minecraft("slowness"), 400, 0));
    zombie.addEffect(EffectInstance.of(Id.minecraft("strength"), 100, 0));
    bench.player.setSprinting(true);

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(bench.player.hasEffect(Id.minecraft("strength"))).isTrue();
    assertThat(bench.player.hasEffect(Id.minecraft("speed"))).isFalse();
    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
  }

  @Test
  void aWeakenedTargetGivesNothing() {
    learn(3);
    zombie.addEffect(EffectInstance.of(Id.minecraft("weakness"), 200, 0));
    bench.player.setSprinting(true);

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(zombie.hasEffect(Id.minecraft("weakness"))).isTrue();
    assertThat(bench.player.effects()).isEmpty();
  }

  @Test
  void aTargetWithNoEffectGivesNothing() {
    learn(3);
    bench.player.setSprinting(true);

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(bench.player.effects()).isEmpty();
  }
}
