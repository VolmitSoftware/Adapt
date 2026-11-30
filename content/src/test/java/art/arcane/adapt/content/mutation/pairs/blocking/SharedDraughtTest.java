package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Brewing, third ability: Shared Draught passes your helpful effects to a covered ally. */
class SharedDraughtTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "brewing", SkillBrewing.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  private static final Id SPEED = Id.minecraft("speed");
  private static final Id POISON = Id.minecraft("poison");

  @Test
  void aCoveredAllyGetsYourHelpfulEffectsForFiveSeconds() {
    shield.ability(AbilitySlot.THIRD, 1, SharedDraught.class);
    effects();
    FakePlayer ally = shield.woundedAlly();
    shield.guard();

    shield.hitAlly(ally, shield.zombie(2.5D, 2.5D), 6D);

    assertThat(ally.effect(SPEED).durationTicks()).isEqualTo(100);
    assertThat(ally.effect(SPEED).amplifier()).isEqualTo(1);
    assertThat(ally.hasEffect(POISON)).isFalse();
  }

  @Test
  void theTopLevelSharesLongerButOncePerAllyEveryTwentySeconds() {
    shield.ability(AbilitySlot.THIRD, 3, SharedDraught.class);
    effects();
    FakePlayer ally = shield.woundedAlly();
    shield.guard();
    FakeLiving attacker = shield.zombie(2.5D, 2.5D);
    shield.hitAlly(ally, attacker, 6D);
    assertThat(ally.effect(SPEED).durationTicks()).isEqualTo(200);

    ally.removeEffect(SPEED);
    shield.hitAlly(ally, attacker, 6D);

    assertThat(ally.hasEffect(SPEED)).isFalse();
  }

  @Test
  void aHealthyAllyIsNotCovered() {
    shield.ability(AbilitySlot.THIRD, 3, SharedDraught.class);
    effects();
    FakePlayer ally = shield.woundedAlly();
    ally.setHealth(ally.maxHealth());
    shield.guard();

    shield.hitAlly(ally, shield.zombie(2.5D, 2.5D), 6D);

    assertThat(ally.hasEffect(SPEED)).isFalse();
  }

  private void effects() {
    shield.bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    shield.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    shield.bench.player.addEffect(EffectInstance.of(SPEED, 6000, 1));
    shield.bench.player.addEffect(EffectInstance.of(POISON, 6000, 0));
  }
}
