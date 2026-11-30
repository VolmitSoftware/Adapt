package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosBorrowedTime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Chronos, first ability: Stolen Seconds lengthens buffs and pays back debt on each kill. */
class StolenSecondsTest {
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillChronos.class));
    bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    bench.platform.host().effect(SLOWNESS, EffectCategory.HARMFUL, false);
    bench.player.addEffect(EffectInstance.of(SPEED, 100, 0));
    bench.player.addEffect(EffectInstance.of(SLOWNESS, 100, 0));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aKillAddsHalfASecondToBeneficialEffectsAtTheFirstLevel() {
    bench.ability("tragoul", "chronos", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("tragoul", "chronos", AbilitySlot.FIRST, StolenSeconds.class)).isNotNull();

    kill();

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(110);
    assertThat(bench.player.effect(SLOWNESS).durationTicks()).isEqualTo(100);
  }

  @Test
  void aKillPaysBackWholePulsesOfBorrowedTimeDebt() {
    bench.ability("tragoul", "chronos", AbilitySlot.FIRST, 1);
    ChronosBorrowedTime borrowed = OverflowHealBench.learn(bench, "chronos", ChronosBorrowedTime.class, 1);
    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 10D);
    double owed = borrowed.debt.owed(bench.player.uuid());
    assertThat(owed).isPositive();

    kill();

    double paid = owed - borrowed.debt.owed(bench.player.uuid());
    assertThat(paid).isPositive().isLessThanOrEqualTo(0.5D + 1.0E-9D);
  }

  @Test
  void theTopLevelAddsTwoSeconds() {
    bench.ability("tragoul", "chronos", AbilitySlot.FIRST, 3);

    kill();

    assertThat(bench.player.effect(SPEED).durationTicks()).isCloseTo(140, within(0));
  }

  @Test
  void aPlayerWhoHasNotLearnedItStealsNoTime() {
    bench.kit.mutate("tragoul", "chronos");

    kill();

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(100);
  }

  private void kill() {
    FakeLiving victim = OverflowHealBench.zombie(bench, 2D, 2D);
    victim.setDead(true);
    bench.adapt.post(new EntityDeathEvent(victim, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        List.of(), 0));
  }
}
