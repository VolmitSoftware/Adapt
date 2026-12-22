package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Agility, second ability: Slip Through lets a melee blow pass through a sprinting player. */
class SlipThroughTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;
  private FakePlayer foe;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillAgility.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    foe = bench.platform.player("Foe", 3.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSprintingPlayerTakesNoHitAndFlickersAStepAheadStillSprinting() {
    learn(1);
    Loc before = bench.player.location();

    EntityDamageByEntityEvent e = struck(zombie, DamageCause.ENTITY_ATTACK);
    bench.advance(1);

    assertThat(e.isCancelled()).isTrue();
    assertThat(bench.player.location().distance(before)).isCloseTo(1.5D, within(1.0E-9D));
    assertThat(bench.player.isSprinting()).isTrue();
  }

  @Test
  void aWalkingPlayerTakesTheHit() {
    learn(1);
    bench.player.setSprinting(false);

    assertThat(struck(zombie, DamageCause.ENTITY_ATTACK).isCancelled()).isFalse();
  }

  @Test
  void aSweepHitPhasesButAProjectileDoesNot() {
    learn(1);
    assertThat(struck(zombie, DamageCause.PROJECTILE).isCancelled()).as("projectile").isFalse();
    assertThat(struck(zombie, DamageCause.ENTITY_SWEEP_ATTACK).isCancelled()).as("sweep").isTrue();
  }

  @Test
  void aSecondMobBlowWaitsOutTheRechargeAndTheRechargeShrinksWithTheLevel() {
    learn(1);
    assertThat(struck(zombie, DamageCause.ENTITY_ATTACK).isCancelled()).isTrue();
    clock.advance(3_900L);
    assertThat(struck(zombie, DamageCause.ENTITY_ATTACK).isCancelled()).as("1 level, 3.9 s").isFalse();
    clock.advance(200L);
    assertThat(struck(zombie, DamageCause.ENTITY_ATTACK).isCancelled()).as("1 level, 4.1 s").isTrue();
  }

  @Test
  void theTopLevelRechargesInTwoSeconds() {
    learn(3);
    assertThat(struck(zombie, DamageCause.ENTITY_ATTACK).isCancelled()).isTrue();
    clock.advance(2_100L);
    assertThat(struck(zombie, DamageCause.ENTITY_ATTACK).isCancelled()).isTrue();
  }

  @Test
  void mobAndPlayerBlowsKeepSeparateRechargesAndPlayersWaitSixSeconds() {
    learn(3);
    assertThat(struck(zombie, DamageCause.ENTITY_ATTACK).isCancelled()).as("mob").isTrue();
    assertThat(struck(foe, DamageCause.ENTITY_ATTACK).isCancelled()).as("player right after the mob").isTrue();
    clock.advance(5_900L);
    assertThat(struck(foe, DamageCause.ENTITY_ATTACK).isCancelled()).as("player at 5.9 s").isFalse();
    clock.advance(200L);
    assertThat(struck(foe, DamageCause.ENTITY_ATTACK).isCancelled()).as("player at 6.1 s").isTrue();
  }

  @Test
  void aRefusedShiftLetsTheHitLand() {
    learn(1);
    bench.world.set(0, SignatureBench.Y, 2, "stone");
    bench.world.set(0, SignatureBench.Y + 1, 2, "stone");
    Loc before = bench.player.location();

    EntityDamageByEntityEvent e = struck(zombie, DamageCause.ENTITY_ATTACK);

    assertThat(e.isCancelled()).isFalse();
    assertThat(bench.player.location().distance(before)).isZero();
    bench.world.set(0, SignatureBench.Y, 2, "air");
    bench.world.set(0, SignatureBench.Y + 1, 2, "air");
    assertThat(struck(zombie, DamageCause.ENTITY_ATTACK).isCancelled()).as("no recharge was spent").isTrue();
  }

  @Test
  void aPlayerWhoHasNotLearnedItTakesTheHit() {
    bench.kit.mutate("rift", "agility");
    bench.player.setSprinting(true);

    assertThat(struck(zombie, DamageCause.ENTITY_ATTACK).isCancelled()).isFalse();
  }

  private void learn(int level) {
    bench.ability("rift", "agility", AbilitySlot.SECOND, level);
    assertThat(bench.handler("rift", "agility", AbilitySlot.SECOND, SlipThrough.class)).isNotNull();
    bench.player.setSprinting(true);
  }

  private EntityDamageByEntityEvent struck(EntityRef attacker, DamageCause cause) {
    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D));
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, cause,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
