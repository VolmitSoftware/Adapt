package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosBorrowedTime;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowmeld;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Stealth, second ability: Hidden Debt pauses and shrinks debt while melded. */
class HiddenDebtTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillStealth.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void hidingShrinksTheDebtEachSecond() throws ReflectiveOperationException {
    bench.ability("chronos", "stealth", AbilitySlot.SECOND, 1);
    GuardBench.learnBorrowedTime(bench);
    double owed = GuardBench.borrow(bench, 10D);
    melded().add(bench.player.uuid());

    bench.platform.fx().clear();
    tick();

    assertThat(bench.platform.fx().particles()).isEmpty();
    assertThat(GuardKit.owed(bench.player)).isCloseTo(owed * 0.95D, within(1.0E-6D));
  }

  @Test
  void aPulseWhileHiddenIsHeldBack() throws ReflectiveOperationException {
    bench.ability("chronos", "stealth", AbilitySlot.SECOND, 3);
    ChronosBorrowedTime borrowed = GuardBench.learnBorrowedTime(bench);
    double owed = GuardBench.borrow(bench, 10D);
    melded().add(bench.player.uuid());
    EntityDamageEvent[] pulse = new EntityDamageEvent[1];

    borrowed.debt.whilePaying(() -> pulse[0] = bench.adapt.post(new EntityDamageEvent(bench.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 0.5D, FinalDamage.IDENTITY)));

    assertThat(pulse[0].isCancelled()).isTrue();
    assertThat(GuardKit.owed(bench.player)).isCloseTo(owed + 0.5D, within(1.0E-6D));
  }

  @Test
  void inTheOpenTheDebtStays() {
    bench.ability("chronos", "stealth", AbilitySlot.SECOND, 3);
    GuardBench.learnBorrowedTime(bench);
    double owed = GuardBench.borrow(bench, 10D);

    tick();

    assertThat(GuardKit.owed(bench.player)).isCloseTo(owed, within(1.0E-6D));
  }

  @AfterEach
  void unmeld() throws ReflectiveOperationException {
    melded().remove(bench.player.uuid());
  }

  private void tick() {
    bench.handler("chronos", "stealth", AbilitySlot.SECOND, HiddenDebt.class).onTick();
    bench.advance(1);
  }

  @SuppressWarnings("unchecked")
  private static Set<UUID> melded() throws ReflectiveOperationException {
    Field field = StealthShadowmeld.class.getDeclaredField("MELDED");
    field.setAccessible(true);
    return (Set<UUID>) field.get(null);
  }
}
