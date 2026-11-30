package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Nether, third ability: Crouched Ember fireproofs you after a crouched kill. */
class CrouchedEmberTest {
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillNether.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aCrouchedKillGivesFiveSecondsOfFireResistanceAtTheFirstLevel() {
    bench.ability("stealth", "nether", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "nether", AbilitySlot.THIRD, CrouchedEmber.class)).isNotNull();
    bench.player.setSneaking(true);

    kill();

    EffectInstance effect = bench.player.effect(FIRE_RESISTANCE);
    assertThat(effect).isNotNull();
    assertThat(effect.durationTicks()).isEqualTo(100);
  }

  @Test
  void theTopLevelGivesFifteenSeconds() {
    bench.ability("stealth", "nether", AbilitySlot.THIRD, 3);
    bench.player.setSneaking(true);

    kill();

    assertThat(bench.player.effect(FIRE_RESISTANCE).durationTicks()).isEqualTo(300);
  }

  @Test
  void aStandingKillOrAPlayerWithoutTheAbilityGetsNothing() {
    bench.ability("stealth", "nether", AbilitySlot.THIRD, 3);
    kill();
    assertThat(bench.player.hasEffect(FIRE_RESISTANCE)).as("standing").isFalse();

    bench.kit.learn("stealth", "nether", AbilitySlot.THIRD, 0);
    bench.player.setSneaking(true);
    kill();
    assertThat(bench.player.hasEffect(FIRE_RESISTANCE)).as("not learned").isFalse();
  }

  private void kill() {
    PairTests.kill(bench);
  }
}
