package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglassGuard;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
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

/** Unarmed leading Chronos, third ability: Quiet Hours winds the rewind cooldown while meditating. */
class QuietHoursTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillChronos.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private QuietHours learn(int level) {
    bench.ability("unarmed", "chronos", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "chronos", AbilitySlot.THIRD, QuietHours.class);
  }

  private long cooldownLeft() {
    return ChronosHourglassGuard.DEATH_SAVE.remaining(bench.player, System.currentTimeMillis());
  }

  @Test
  void meditatingTakesHalfASecondMoreOffTheRewindCooldownAtTheFirstLevel() {
    QuietHours hours = learn(1);
    ChronosHourglassGuard.DEATH_SAVE.activate(bench.player, System.currentTimeMillis(), 60_000L);
    moves.meditate();
    long before = cooldownLeft();

    hours.onTick();

    assertThat(before - cooldownLeft()).isBetween(480L, 600L);
  }

  @Test
  void theTopLevelTakesAndAHalfSecondsMore() {
    QuietHours hours = learn(3);
    ChronosHourglassGuard.DEATH_SAVE.activate(bench.player, System.currentTimeMillis(), 60_000L);
    moves.meditate();
    long before = cooldownLeft();

    hours.onTick();

    assertThat(before - cooldownLeft()).isBetween(1480L, 1600L);
  }

  @Test
  void standingDoesNotSpeedTheCooldown() {
    QuietHours hours = learn(3);
    ChronosHourglassGuard.DEATH_SAVE.activate(bench.player, System.currentTimeMillis(), 60_000L);
    long before = cooldownLeft();

    hours.onTick();

    assertThat(before - cooldownLeft()).isLessThan(100L);
  }
}
