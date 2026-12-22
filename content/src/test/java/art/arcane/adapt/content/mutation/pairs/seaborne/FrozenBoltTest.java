package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Chronos, second ability: Frozen Bolt holds what a thrown trident hits. */
class FrozenBoltTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillChronos.class, "chronos");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  private SeaMob mob(String type, double x) {
    SeaMob mob = sea.bench.world.add(new SeaMob(Id.minecraft(type), new Loc(sea.bench.world, x, SignatureBench.Y, 0.5D)));
    mob.trait(EntityTrait.MONSTER);
    return mob;
  }

  private void throwAt(SeaMob mob) {
    sea.tridentHit(sea.throwTrident(), mob, 6D);
  }

  @Test
  void aThrownHitHoldsTheMobForTheLevelTimeThenLetsGo() {
    sea.ability(AbilitySlot.SECOND, 1, FrozenBolt.class);
    SeaMob zombie = mob("zombie", 3.5D);

    throwAt(zombie);
    sea.bench.advance(1);
    boolean held = !zombie.hasAi();
    sea.bench.advance(38);
    boolean stillHeld = !zombie.hasAi();
    sea.bench.advance(4);

    assertThat(held).isTrue();
    assertThat(stillHeld).isTrue();
    assertThat(zombie.hasAi()).isTrue();
  }

  @Test
  void aHigherLevelHoldsLonger() {
    sea.ability(AbilitySlot.SECOND, 3, FrozenBolt.class);
    SeaMob zombie = mob("zombie", 3.5D);

    throwAt(zombie);
    sea.bench.advance(60);
    boolean stillHeld = !zombie.hasAi();
    sea.bench.advance(24);

    assertThat(stillHeld).isTrue();
    assertThat(zombie.hasAi()).isTrue();
  }

  @Test
  void aStruckPlayerIsSlowedNotHeld() {
    sea.ability(AbilitySlot.SECOND, 1, FrozenBolt.class);
    FakePlayer rival = sea.bench.platform.player("Rival", 3.5D, SignatureBench.Y, 0.5D);
    sea.bench.world.add(rival);

    sea.tridentHit(sea.throwTrident(), rival, 6D);

    assertThat(rival.effect(Id.minecraft("slowness"))).isNotNull();
    assertThat(rival.effect(Id.minecraft("slowness")).amplifier()).isEqualTo(1);
  }

  @Test
  void aWetThrowHoldsHostilesWithinThreeBlocksOfTheTarget() {
    sea.ability(AbilitySlot.SECOND, 1, FrozenBolt.class);
    sea.rain();
    SeaMob target = mob("zombie", 3.5D);
    SeaMob near = mob("skeleton", 5.5D);
    SeaMob far = mob("zombie", 8.5D);

    throwAt(target);
    sea.bench.advance(1);

    assertThat(target.hasAi()).isFalse();
    assertThat(near.hasAi()).isFalse();
    assertThat(far.hasAi()).isTrue();
  }

  @Test
  void aDryThrowHoldsOnlyTheTarget() {
    sea.ability(AbilitySlot.SECOND, 1, FrozenBolt.class);
    SeaMob target = mob("zombie", 3.5D);
    SeaMob near = mob("skeleton", 5.5D);

    throwAt(target);
    sea.bench.advance(1);

    assertThat(target.hasAi()).isFalse();
    assertThat(near.hasAi()).isTrue();
  }

  @Test
  void theCooldownBlocksTheNextHold() {
    sea.ability(AbilitySlot.SECOND, 1, FrozenBolt.class);
    SeaMob first = mob("zombie", 3.5D);
    SeaMob second = mob("zombie", 6.5D);

    throwAt(first);
    throwAt(second);
    sea.bench.advance(1);

    assertThat(first.hasAi()).isFalse();
    assertThat(second.hasAi()).isTrue();
  }

  @Test
  void aBossIsHeldForHalfTheTime() {
    sea.ability(AbilitySlot.SECOND, 1, FrozenBolt.class);
    SeaMob boss = mob("zombie", 3.5D);
    boss.trait(EntityTrait.BOSS);

    throwAt(boss);
    sea.bench.advance(1);
    boolean held = !boss.hasAi();
    sea.bench.advance(22);

    assertThat(held).isTrue();
    assertThat(boss.hasAi()).isTrue();
  }

  @Test
  void aMeleeHitHoldsNothing() {
    sea.ability(AbilitySlot.SECOND, 1, FrozenBolt.class);
    SeaMob zombie = mob("zombie", 1.5D);

    sea.punch(zombie, 4D);
    sea.bench.advance(1);

    assertThat(zombie.hasAi()).isTrue();
  }

  @Test
  void theStasisLockIsDrawnRoundTheMobForTheWholeHold() {
    sea.ability(AbilitySlot.SECOND, 1, FrozenBolt.class);
    SeaMob mob = mob("zombie", 3.5D);

    try (SeaborneCueSpy spy = new SeaborneCueSpy()) {
      throwAt(mob);
      sea.bench.advance(1);

      SeaborneCueSpy.Sent lock = spy.named("frozen_bolt").getFirst();
      assertThat(lock.args().integer("ticks", 0)).isEqualTo(40);
      assertThat(lock.args().number("radius", 0D)).isEqualTo(mob.width() * 0.5D + 0.5D);
      assertThat(lock.at().position()).isEqualTo(mob.location().position().add(0D, mob.height() * 0.5D, 0D));
    }
  }
}
