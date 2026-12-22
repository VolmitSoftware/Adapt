package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosBorrowedTime;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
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

/** Axes leading Chronos, third ability: Growth Rings defers part of every hit taken with an axe and kills erase the debt. */
class GrowthRingsTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillChronos.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aShareOfEveryHitIsDeferredAtLevelOne() {
    axes.bench.ability("axes", "chronos", AbilitySlot.THIRD, 1);

    EntityDamageEvent hit = hit(10D);

    assertThat(hit.damage()).isCloseTo(10D * (1D - borrowedShare()) * 0.8D, within(1.0E-6D));
  }

  @Test
  void theDeferredShareGrowsWithTheLevel() {
    axes.bench.ability("axes", "chronos", AbilitySlot.THIRD, 3);

    EntityDamageEvent hit = hit(10D);

    assertThat(hit.damage()).isCloseTo(10D * (1D - borrowedShare()) * 0.6D, within(1.0E-6D));
    assertThat(owed()).isCloseTo(10D - hit.damage(), within(1.0E-6D));
  }

  @Test
  void anAxeKillErasesDebtPerLevel() {
    axes.bench.ability("axes", "chronos", AbilitySlot.THIRD, 3);
    hit(15D);
    hit(15D);
    double before = owed();

    axes.kill(MutationKit.zombie(axes.bench.world, 2.5D, 61D, 0.5D));

    assertThat(owed()).isCloseTo(before - 8D, within(1.0E-6D));
  }

  @Test
  void aKillWithoutAnAxeErasesNothing() {
    axes.bench.ability("axes", "chronos", AbilitySlot.THIRD, 3);
    hit(15D);
    double before = owed();
    axes.bench.player.holding(FakeItem.empty());

    axes.kill(MutationKit.zombie(axes.bench.world, 2.5D, 61D, 0.5D));

    assertThat(owed()).isEqualTo(before);
  }

  @Test
  void aFarmedKillErasesNothing() {
    axes.bench.ability("axes", "chronos", AbilitySlot.THIRD, 3);
    hit(15D);
    double before = owed();
    FakeLiving farmed = MutationKit.zombie(axes.bench.world, 2.5D, 61D, 0.5D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);

    axes.kill(farmed);

    assertThat(owed()).isEqualTo(before);
  }

  @Test
  void aHitThatKillsAfterDeferralStillKills() {
    axes.bench.ability("axes", "chronos", AbilitySlot.THIRD, 3);
    axes.bench.player.setHealth(1D);

    EntityDamageEvent hit = hit(10D);

    assertThat(hit.damage()).isCloseTo(10D * (1D - borrowedShare()), within(1.0E-6D));
  }

  @Test
  void aBareHandedHitIsNotDeferredByTheAbility() {
    axes.bench.ability("axes", "chronos", AbilitySlot.THIRD, 3);
    axes.bench.player.holding(FakeItem.empty());

    EntityDamageEvent hit = hit(10D);

    assertThat(hit.damage()).isCloseTo(10D * (1D - borrowedShare()), within(1.0E-6D));
  }

  @Test
  void withoutTheAbilityNothingExtraIsDeferred() {
    axes.bench.kit.mutate("axes", "chronos");

    EntityDamageEvent hit = hit(10D);

    assertThat(hit.damage()).isCloseTo(10D * (1D - borrowedShare()), within(1.0E-6D));
  }

  /** What Borrowed Time itself defers of a hit at the bench player's level, which the pair stacks on. */
  private double borrowedShare() {
    ChronosBorrowedTime borrowed = PairAbility.owned(ChronosBorrowedTime.ID, ChronosBorrowedTime.class);
    return borrowed.deferShare(axes.bench.player);
  }

  private double owed() {
    ChronosBorrowedTime borrowed = PairAbility.owned(ChronosBorrowedTime.ID, ChronosBorrowedTime.class);
    return borrowed.debt.owed(axes.bench.player.uuid());
  }

  private EntityDamageEvent hit(double damage) {
    return axes.bench.adapt.post(new EntityDamageEvent(axes.bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, FinalDamage.IDENTITY));
  }
}
