package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosBorrowedTime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Herbalism, third ability: Borrowed Harvest pays debt pulses from food. */
class BorrowedHarvestTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillHerbalism.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void fortyPercentOfAPulseComesFromFoodAtTheFirstLevel() {
    bench.ability("chronos", "herbalism", AbilitySlot.THIRD, 1);
    ChronosBorrowedTime borrowed = GuardBench.learnBorrowedTime(bench);
    bench.player.setFoodLevel(20);

    EntityDamageEvent pulse = pulse(borrowed, true);

    assertThat(pulse.damage()).isCloseTo(1.2D, within(1.0E-6D));
  }

  @Test
  void anEmptyStomachPaysNothing() {
    bench.ability("chronos", "herbalism", AbilitySlot.THIRD, 3);
    ChronosBorrowedTime borrowed = GuardBench.learnBorrowedTime(bench);
    bench.player.setFoodLevel(1);
    bench.player.setSaturation(0F);

    assertThat(pulse(borrowed, true).damage()).isEqualTo(2D);
  }

  @Test
  void otherDamageIsNotPaidFromFood() {
    bench.ability("chronos", "herbalism", AbilitySlot.THIRD, 3);
    ChronosBorrowedTime borrowed = GuardBench.learnBorrowedTime(bench);
    bench.player.setFoodLevel(20);

    assertThat(pulse(borrowed, false).damage()).isCloseTo(2D * (1D - borrowed.deferShare(bench.player)), within(1.0E-6D));
  }

  private EntityDamageEvent pulse(ChronosBorrowedTime borrowed, boolean paying) {
    AtomicReference<EntityDamageEvent> posted = new AtomicReference<>();
    Runnable hit = () -> posted.set(bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, FinalDamage.IDENTITY)));
    if (paying) {
      borrowed.debt.whilePaying(hit);
    } else {
      bench.player.setFoodLevel(20);
      hit.run();
    }
    return posted.get();
  }
}
