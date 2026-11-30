package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.upgraded.Trueflight;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Ranged, first ability: Marked Cut locks a sword target as Heartseeker's target. */
class MarkedCutTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillRanged.class));
    bench.player.holding(FakeItem.tool("iron_sword", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSwordHitLocksTheTargetForTheNextShot() {
    Trueflight trueflight = learn(1);
    TargetingMob zombie = TargetingMob.monster(bench, 1.5D, 0.5D);

    bench.kit.hit(bench.player, zombie, 2D, false);
    shoot();

    assertThat(trueflight.locks.get(bench.player.uuid()).target()).isSameAs(zombie);
  }

  @Test
  void theLockRunsOutAfterFourSecondsAtTheFirstLevel() {
    Trueflight trueflight = learn(1);
    TargetingMob zombie = TargetingMob.monster(bench, 1.5D, 0.5D);
    bench.kit.hit(bench.player, zombie, 2D, false);
    shoot();

    assertThat(trueflight.locks.get(bench.player.uuid()).expiresAt() - System.currentTimeMillis())
        .isBetween(3_000L, 4_000L);
  }

  @Test
  void aSecondTargetWithinTheCooldownIsNotLocked() {
    Trueflight trueflight = learn(1);
    TargetingMob first = TargetingMob.monster(bench, 1.5D, 0.5D);
    TargetingMob second = TargetingMob.monster(bench, 1.5D, 2.5D);

    bench.kit.hit(bench.player, first, 2D, false);
    bench.kit.hit(bench.player, second, 2D, false);
    shoot();

    assertThat(trueflight.locks.get(bench.player.uuid()).target()).isSameAs(first);
  }

  @Test
  void withoutTrueflightNothingLocks() {
    bench.ability("swords", "ranged", AbilitySlot.FIRST, 3);
    TargetingMob zombie = TargetingMob.monster(bench, 1.5D, 0.5D);

    bench.kit.hit(bench.player, zombie, 2D, false);
    shoot();

    Trueflight trueflight = PairAbility.owned(Trueflight.ID, Trueflight.class);
    assertThat(trueflight.locks.get(bench.player.uuid())).isNull();
  }

  private void shoot() {
    FakeProjectile bolt = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(bench.world, 0.5D, SignatureBench.Y + 1.5D, 0.5D)));
    bench.adapt.post(new EntityShootBowEvent(bench.player, FakeItem.of("crossbow"), FakeItem.of("arrow"), bolt,
        Hand.MAIN_HAND, 1F, true));
  }

  private Trueflight learn(int level) {
    bench.ability("swords", "ranged", AbilitySlot.FIRST, level);
    assertThat(bench.handler("swords", "ranged", AbilitySlot.FIRST, MarkedCut.class)).isNotNull();
    return bench.upgrade("ranged", Trueflight.class, 1);
  }
}
