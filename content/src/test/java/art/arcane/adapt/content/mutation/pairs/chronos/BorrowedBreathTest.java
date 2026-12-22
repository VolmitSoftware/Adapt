package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Seaborne, third ability: Borrowed Breath defers drowning and forgives it on surfacing. */
class BorrowedBreathTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillSeaborne.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theDiverCanBorrowAirBeforeDrowningButNotTwiceInARow() {
    bench.ability("chronos", "seaborne", AbilitySlot.THIRD, 3);
    GuardBench.learnBorrowedTime(bench);
    bench.player.setInWater(true);
    bench.player.setRemainingAir(90);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    assertThat(bench.player.remainingAir()).isEqualTo(bench.player.maximumAir());
    bench.player.setRemainingAir(90);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    assertThat(bench.player.remainingAir()).isEqualTo(90);
  }

  @Test
  void drowningIsDeferredAndForgivenOnSurfacing() {
    bench.ability("chronos", "seaborne", AbilitySlot.THIRD, 1);
    GuardBench.learnBorrowedTime(bench);
    double owedBefore = GuardBench.borrow(bench, 10D);
    bench.player.setRemainingAir(0);

    EntityDamageEvent drowning = drown();

    assertThat(drowning.damage()).isLessThan(1.5D);
    assertThat(GuardKit.owed(bench.player)).isGreaterThan(owedBefore + 0.5D - 1.0E-6D);
    bench.player.setRemainingAir(bench.player.maximumAir());
    double owedUnderwater = GuardKit.owed(bench.player);
    bench.handler("chronos", "seaborne", AbilitySlot.THIRD, BorrowedBreath.class).onTick();
    bench.advance(1);

    assertThat(GuardKit.owed(bench.player)).isCloseTo(owedUnderwater - 0.5D, within(1.0E-6D));
  }

  @Test
  void withoutTheAbilityOnlyBorrowedTimeDefersDrowning() {
    bench.kit.mutate("chronos", "seaborne");
    double share = GuardKit.borrowedTime().deferShare(bench.player);
    bench.player.setRemainingAir(0);

    assertThat(drown().damage()).isCloseTo(2D * (1D - share), within(1.0E-6D));
  }

  private EntityDamageEvent drown() {
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.DROWNING, Id.minecraft("drown"), 2D,
        FinalDamage.IDENTITY));
  }
}
