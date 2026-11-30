package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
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
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Unarmed, third ability: Punch Interest pays debt off with bare hand punches. */
class PunchInterestTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillUnarmed.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBareHandPunchPaysHalfAHeartAtTheFirstLevel() {
    bench.ability("chronos", "unarmed", AbilitySlot.THIRD, 1);
    GuardBench.learnBorrowedTime(bench);
    double owed = GuardBench.borrow(bench, 10D);

    bench.kit.hit(bench.player, MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D), 1D, false);

    assertThat(GuardKit.owed(bench.player)).isCloseTo(owed - 0.5D, within(1.0E-6D));
  }

  @Test
  void aPunchNeverClearsMoreThanIsOwed() {
    bench.ability("chronos", "unarmed", AbilitySlot.THIRD, 3);
    GuardBench.learnBorrowedTime(bench);
    GuardBench.borrow(bench, 3D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(GuardKit.owed(bench.player)).isZero();
  }

  @Test
  void aSwordHitLeavesTheDebt() {
    bench.ability("chronos", "unarmed", AbilitySlot.THIRD, 3);
    GuardBench.learnBorrowedTime(bench);
    double owed = GuardBench.borrow(bench, 10D);
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    bench.kit.hit(bench.player, MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D), 1D, false);

    assertThat(GuardKit.owed(bench.player)).isCloseTo(owed, within(1.0E-6D));
  }
}
