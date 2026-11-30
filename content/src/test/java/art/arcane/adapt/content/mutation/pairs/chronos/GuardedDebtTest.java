package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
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
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Blocking, first ability: Guarded Debt erases debt on blocked hits. */
class GuardedDebtTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillBlocking.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBlockedHitErasesHalfAHeartOfDebtAtTheFirstLevel() {
    bench.ability("chronos", "blocking", AbilitySlot.FIRST, 1);
    GuardBench.learnBorrowedTime(bench);
    double owed = GuardBench.borrow(bench, 10D);
    assertThat(owed).isGreaterThan(1D);

    block(true);

    assertThat(GuardKit.owed(bench.player)).isCloseTo(owed - 0.5D, within(1.0E-6D));
  }

  @Test
  void theTopLevelErasesTwoPerBlock() {
    bench.ability("chronos", "blocking", AbilitySlot.FIRST, 3);
    GuardBench.learnBorrowedTime(bench);
    double owed = GuardBench.borrow(bench, 10D);

    block(true);

    assertThat(GuardKit.owed(bench.player)).isCloseTo(owed - 2D, within(1.0E-6D));
  }

  @Test
  void anUnblockedHitLeavesTheDebt() {
    bench.ability("chronos", "blocking", AbilitySlot.FIRST, 3);
    GuardBench.learnBorrowedTime(bench);
    double owed = GuardBench.borrow(bench, 10D);

    block(false);

    assertThat(GuardKit.owed(bench.player)).isCloseTo(owed, within(1.0E-6D));
  }

  private void block(boolean raised) {
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    bench.player.setBlocking(raised);
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);
    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 0.5D, false, FinalDamage.IDENTITY, (double base) -> base));
  }
}
