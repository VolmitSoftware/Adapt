package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.chronos.BurningCreeper;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Chronos, first ability: Stopped Impact freezes the crater of a smash and thaws it with the held damage. */
class StoppedImpactTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id MAGIC = Id.minecraft("magic");

  @TempDir
  Path data;

  private KineticsBench k;
  private FakeLiving struck;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "chronos", SkillChronos.class);
    k.bench.platform.host().effect(SLOWNESS, EffectCategory.HARMFUL, false);
    k.holdMace();
    struck = k.zombie(1.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aSmashFreezesFoesInReachAndLeavesTheFarOnesMoving() {
    k.learn(AbilitySlot.FIRST, 1, StoppedImpact.class);
    FakeLiving near = k.zombie(3.5D, 0.5D);
    FakeLiving far = k.zombie(9.0D, 0.5D);

    k.smash(struck, 4F);

    assertThat(struck.hasAi()).isFalse();
    assertThat(near.hasAi()).isFalse();
    assertThat(near.hasGravity()).isFalse();
    assertThat(far.hasAi()).isTrue();
  }

  @Test
  void aLitCreeperInTheCraterDoesNotExplodeWhileFrozen() {
    k.learn(AbilitySlot.FIRST, 3, StoppedImpact.class);
    BurningCreeper creeper = BurningCreeper.at(k.bench.world, 3.5D, SignatureBench.Y, 0.5D, 10);

    k.smash(struck, 4F);
    creeper.burn(() -> k.bench.advance(1), 35);

    assertThat(creeper.exploded()).isFalse();
    creeper.burn(() -> k.bench.advance(1), 30);
    assertThat(creeper.exploded()).isTrue();
  }

  @Test
  void theThawDealsEveryHeldHitAtOnceRaisedByTwentyPercent() {
    k.learn(AbilitySlot.FIRST, 1, StoppedImpact.class);
    FakeLiving near = k.zombie(3.5D, 0.5D);
    k.smash(struck, 4F);

    EntityDamageEvent first = hit(near, 5D);
    EntityDamageEvent second = hit(near, 3D);
    k.bench.advance(10);
    boolean stillHeld = near.damageTaken() == 0D && !near.hasAi();
    k.bench.advance(12);

    assertThat(first.isCancelled()).isTrue();
    assertThat(second.isCancelled()).isTrue();
    assertThat(stillHeld).isTrue();
    assertThat(near.damageTaken()).isCloseTo(8D * 1.2D, within(1.0E-9D));
    assertThat(near.hasAi()).isTrue();
    assertThat(near.hasGravity()).isTrue();
    assertThat(near.lastDamageSource()).isEqualTo(k.bench.player);
  }

  @Test
  void theSmashHitItselfIsNotHeld() {
    k.learn(AbilitySlot.FIRST, 1, StoppedImpact.class);
    k.bench.player.setFallDistance(4F);
    k.bench.adapt.post(new EntityAttemptSmashAttackEvent(k.bench.player, struck, k.bench.player.inventory().mainHand(),
        true, UseResult.DEFAULT));

    EntityDamageEvent smashHit = hit(struck, 6D);
    k.bench.advance(2);
    EntityDamageEvent laterHit = hit(struck, 6D);

    assertThat(struck.hasAi()).isFalse();
    assertThat(smashHit.isCancelled()).isFalse();
    assertThat(laterHit.isCancelled()).isTrue();
  }

  @Test
  void aLevelThreeSmashReachesSixBlocksHoldsFortyTicksAndRaisesTheThawByForty() {
    k.learn(AbilitySlot.FIRST, 3, StoppedImpact.class);
    FakeLiving edge = k.zombie(7.0D, 0.5D);
    k.smash(struck, 4F);

    hit(edge, 5D);
    k.bench.advance(30);
    boolean stillHeld = !edge.hasAi();
    k.bench.advance(12);

    assertThat(stillHeld).isTrue();
    assertThat(edge.hasAi()).isTrue();
    assertThat(edge.damageTaken()).isCloseTo(5D * 1.4D, within(1.0E-9D));
  }

  @Test
  void aLevelOneSmashDoesNotReachFiveAndAHalfBlocks() {
    k.learn(AbilitySlot.FIRST, 1, StoppedImpact.class);
    FakeLiving edge = k.zombie(7.0D, 0.5D);

    k.smash(struck, 4F);

    assertThat(edge.hasAi()).isTrue();
  }

  @Test
  void playersInReachAreOnlySlowedForHalfASecond() {
    k.learn(AbilitySlot.FIRST, 1, StoppedImpact.class);
    FakePlayer rival = k.bench.world.add(new FakePlayer("Rival", new Loc(k.bench.world, 2.5D, SignatureBench.Y, 0.5D)));

    k.smash(struck, 4F);
    EntityDamageEvent rivalHit = hit(rival, 4D);

    assertThat(rival.effect(SLOWNESS).amplifier()).isEqualTo(3);
    assertThat(rival.effect(SLOWNESS).durationTicks()).isEqualTo(10);
    assertThat(rivalHit.isCancelled()).isFalse();
  }

  @Test
  void bossesAreOnlySlowedAndTheirDamageIsNotHeld() {
    k.learn(AbilitySlot.FIRST, 1, StoppedImpact.class);
    FakeLiving warden = k.bench.world.add(new FakeLiving(Id.minecraft("warden"),
        new Loc(k.bench.world, 2.5D, SignatureBench.Y, 0.5D)));
    warden.trait(EntityTrait.MONSTER);

    k.smash(struck, 4F);
    EntityDamageEvent bossHit = hit(warden, 4D);

    assertThat(warden.hasAi()).isTrue();
    assertThat(warden.hasEffect(SLOWNESS)).isTrue();
    assertThat(bossHit.isCancelled()).isFalse();
  }

  @Test
  void aSecondSmashInsideTheCooldownFreezesNothing() {
    StoppedImpact ability = k.learn(AbilitySlot.FIRST, 1, StoppedImpact.class);
    k.smash(struck, 4F);
    k.bench.advance(25);
    FakeLiving fresh = k.zombie(1.5D, 3.5D);

    k.smash(fresh, 4F);

    assertThat(ability.cooldownMillis(1)).isEqualTo(12_000L);
    assertThat(k.bench.ready(ability)).isFalse();
    assertThat(fresh.hasAi()).isTrue();
  }

  @Test
  void theCooldownShrinksWithLevel() {
    StoppedImpact ability = k.learn(AbilitySlot.FIRST, 3, StoppedImpact.class);

    assertThat(ability.cooldownMillis(1)).isEqualTo(12_000L);
    assertThat(ability.cooldownMillis(2)).isEqualTo(10_000L);
    assertThat(ability.cooldownMillis(3)).isEqualTo(8_000L);
  }

  @Test
  void logoutThawsEveryoneAndPaysNothing() {
    k.learn(AbilitySlot.FIRST, 1, StoppedImpact.class);
    FakeLiving near = k.zombie(3.5D, 0.5D);
    k.smash(struck, 4F);
    hit(near, 5D);

    k.bench.adapt.post(new PlayerQuitEvent(k.bench.player));
    k.bench.advance(30);

    assertThat(near.hasAi()).isTrue();
    assertThat(struck.hasAi()).isTrue();
    assertThat(near.damageTaken()).isZero();
  }

  @Test
  void protectionKeepsTheCraterFromFreezingAnything() {
    k.learn(AbilitySlot.FIRST, 1, StoppedImpact.class);
    Protector deny = new Denial();
    AdaptApi.protection().register(deny);
    try {
      k.smash(struck, 4F);
    } finally {
      AdaptApi.protection().unregister(deny);
    }

    assertThat(struck.hasAi()).isTrue();
  }

  private EntityDamageEvent hit(EntityRef victim, double amount) {
    return k.bench.adapt.post(new EntityDamageEvent(victim, DamageCause.MAGIC, MAGIC, amount, FinalDamage.IDENTITY));
  }

  /** Refuses every PvE and PvP check, as a protected region does. */
  private static final class Denial implements Protector {
    @Override
    public String name() {
      return "region";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.PVE && check != ProtectionCheck.PVP;
    }
  }
}
