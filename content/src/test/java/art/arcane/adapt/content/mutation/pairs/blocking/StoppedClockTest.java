package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.BurningCreeper;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Chronos, second ability: Stopped Clock freezes a parried attacker and holds your hits on it. */
class StoppedClockTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "chronos", SkillChronos.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  private EntityDamageByEntityEvent swing(LivingRef target, double damage) {
    return BridgedPost.post(shield.bench.adapt.bus(), () -> new EntityDamageByEntityEvent(target, shield.bench.player,
        shield.bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
  }

  @Test
  void aParryStopsTheAttackerAndItsHitsLandTogetherWithTheBonus() {
    shield.ability(AbilitySlot.SECOND, 1, StoppedClock.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);

    assertThat(attacker.effect(SLOWNESS).amplifier()).isGreaterThanOrEqualTo(10);
    assertThat(swing(attacker, 4D).isCancelled()).isTrue();
    assertThat(swing(attacker, 2D).isCancelled()).isTrue();
    assertThat(attacker.damageTaken()).isZero();

    shield.bench.advance(29);
    assertThat(attacker.damageTaken()).isZero();
    shield.bench.advance(2);

    assertThat(attacker.damageTaken()).isCloseTo(6D * 1.25D, within(0.5D));
  }

  @Test
  void aLitCreeperDoesNotExplodeWhileItsClockIsStopped() {
    shield.ability(AbilitySlot.SECOND, 1, StoppedClock.class);
    BurningCreeper creeper = BurningCreeper.at(shield.bench.world, 0.5D, SignatureBench.Y, 2.5D, 15);

    shield.parry(creeper.mob());
    creeper.burn(() -> shield.bench.advance(1), 30);

    assertThat(creeper.exploded()).isFalse();
    creeper.burn(() -> shield.bench.advance(1), 20);
    assertThat(creeper.exploded()).isTrue();
  }

  @Test
  void aHigherLevelStopsLongerAndPaysMore() {
    shield.ability(AbilitySlot.SECOND, 3, StoppedClock.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);
    swing(attacker, 4D);
    shield.bench.advance(31);
    assertThat(attacker.damageTaken()).isZero();
    shield.bench.advance(21);

    assertThat(attacker.damageTaken()).isCloseTo(4D * 1.5D, within(0.5D));
  }

  @Test
  void theSameMobIsNotStoppedAgainInsideTheCooldown() {
    shield.ability(AbilitySlot.SECOND, 1, StoppedClock.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.parry(attacker);
    shield.bench.advance(40);
    attacker.removeEffect(SLOWNESS);

    shield.parry(attacker);

    assertThat(attacker.hasEffect(SLOWNESS)).isFalse();
    assertThat(swing(attacker, 4D).isCancelled()).isFalse();
  }

  @Test
  void aParriedPlayerIsSlowedNotFrozen() {
    shield.ability(AbilitySlot.SECOND, 1, StoppedClock.class);
    FakePlayer foe = shield.bench.platform.player("Foe", 0.5D, 61D, 2.5D);

    shield.parry(foe);

    assertThat(foe.effect(SLOWNESS).amplifier()).isEqualTo(2);
    assertThat(foe.effect(SLOWNESS).durationTicks()).isLessThanOrEqualTo(20);
    assertThat(swing(foe, 4D).isCancelled()).isFalse();
  }

  @Test
  void aPlainBlockStopsNothing() {
    shield.ability(AbilitySlot.SECOND, 3, StoppedClock.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.blocked(attacker, 4D);

    assertThat(attacker.hasEffect(SLOWNESS)).isFalse();
    assertThat(swing(attacker, 4D).isCancelled()).isFalse();
  }

  @Test
  void aMobThatDiesWhileStoppedDropsTheBank() {
    shield.ability(AbilitySlot.SECOND, 1, StoppedClock.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.parry(attacker);
    swing(attacker, 4D);

    attacker.setHealth(0D);
    attacker.setDead(true);
    shield.bench.advance(40);

    assertThat(attacker.health()).isZero();
    assertThat(attacker.damageTaken()).isZero();
  }

  @Test
  void theOwnerLeavingDropsTheBank() {
    shield.ability(AbilitySlot.SECOND, 1, StoppedClock.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.parry(attacker);
    swing(attacker, 4D);

    shield.bench.adapt.post(new PlayerQuitEvent(shield.bench.player));
    shield.bench.advance(40);

    assertThat(attacker.damageTaken()).isZero();
  }
}
