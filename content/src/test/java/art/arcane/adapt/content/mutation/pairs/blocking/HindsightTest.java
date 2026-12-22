package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.TestClocks;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.chronos.ChronosBorrowedTime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerStopUsingItemEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Blocking leading Chronos, third ability: Hindsight rewinds a hit that lands just after the shield comes down. */
class HindsightTest {
  private static final double FAR = 6.5D;
  private static final double NEAR = 2.5D;

  @TempDir
  Path data;

  private ShieldBench shield;
  private MockedStatic<AdaptApi> api;
  private long now;
  private ChronosBorrowedTime borrowed;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "chronos", SkillChronos.class);
    now = AdaptApi.clock().millis();
    api = mockStatic(AdaptApi.class, CALLS_REAL_METHODS);
    api.when(AdaptApi::clock).thenReturn(TestClocks.reading(() -> now));
  }

  @AfterEach
  void stop() {
    try {
      api.close();
    } finally {
      shield.close();
    }
  }

  private Hindsight hindsight(int level) {
    Hindsight ability = shield.ability(AbilitySlot.THIRD, level, Hindsight.class);
    // Borrowed Time has its own wall-clock repayment schedule. Isolate the refund and drive debt explicitly.
    borrowed = Objects.requireNonNull(PairAbility.owned(ChronosBorrowedTime.ID, ChronosBorrowedTime.class));
    borrowed.setInterval(3_600_000L);
    return ability;
  }

  private void move(EntityRef mob, double z) {
    mob.teleport(new Loc(shield.bench.world, 0.5D, SignatureBench.Y, z, 0F, 0F), TeleportCause.PLUGIN);
  }

  /** Watches a mob far off with the shield up, then has it step close and the shield come down. */
  private void guardThenLower(Hindsight ability, FakeLiving mob) {
    shield.shield();
    shield.bench.player.setBlocking(true);
    ability.onTick();
    now += ability.getConfig().historyMillis;
    move(mob, NEAR);
    ability.onTick();
    lower();
  }

  private void lower() {
    shield.bench.player.setBlocking(false);
    shield.bench.adapt.post(new PlayerStopUsingItemEvent(shield.bench.player, shield.bench.player.inventory().offHand(), 20));
  }

  @Test
  void aHitJustAfterLoweringIsRewoundAndTheAttackerPutBack() {
    Hindsight ability = hindsight(1);
    FakeLiving mob = shield.zombie(0.5D, FAR);
    shield.bench.player.setHealth(10D);
    guardThenLower(ability, mob);

    shield.struck(mob, 6D);
    shield.bench.advance(1);

    assertThat(mob.location().z()).isCloseTo(FAR, within(0.01D));
    shield.bench.advance(20);
    assertThat(shield.bench.player.health()).isCloseTo(16D, within(0.01D));
  }

  @Test
  void refundAndDebtTogetherRestoreExactlyWhatThePlayerLost() {
    Hindsight ability = hindsight(1);
    FakeLiving mob = shield.zombie(0.5D, FAR);
    shield.bench.player.setHealth(14D);
    guardThenLower(ability, mob);

    EntityDamageByEntityEvent hit = shield.struck(mob, 6D);
    double deferred = borrowed.debt.owed(shield.bench.player.uuid());
    assertThat(deferred).isPositive();
    assertThat(hit.finalDamage() + deferred).isCloseTo(6D, within(0.01D));
    // The fake event bus computes damage but leaves applying the hit to the caller.
    shield.bench.player.setHealth(14D - hit.finalDamage());
    shield.bench.advance(20);

    assertThat(shield.bench.player.health() - borrowed.debt.owed(shield.bench.player.uuid()))
        .isCloseTo(14D, within(0.01D));
    borrowed.onTick();
    shield.bench.advance(1);
    assertThat(borrowed.debt.owed(shield.bench.player.uuid())).isLessThan(deferred);
    assertThat(shield.bench.player.health() - borrowed.debt.owed(shield.bench.player.uuid()))
        .isCloseTo(14D, within(0.01D));
  }

  @Test
  void theRefundNeverExceedsTheDamageTaken() {
    Hindsight ability = hindsight(1);
    FakeLiving mob = shield.zombie(0.5D, FAR);
    shield.bench.player.setHealth(shield.bench.player.maxHealth() - 2D);
    guardThenLower(ability, mob);

    shield.struck(mob, 6D);
    shield.bench.advance(40);

    assertThat(shield.bench.player.health()).isEqualTo(shield.bench.player.maxHealth());
  }

  @Test
  void aHitAfterTheWindowIsNotRewound() {
    Hindsight ability = hindsight(1);
    FakeLiving mob = shield.zombie(0.5D, FAR);
    shield.bench.player.setHealth(10D);
    guardThenLower(ability, mob);
    now += ability.getConfig().windowMillis + 1L;

    shield.struck(mob, 6D);
    shield.bench.advance(30);

    assertThat(mob.location().z()).isCloseTo(NEAR, within(0.01D));
    assertThat(shield.bench.player.health()).isEqualTo(10D);
  }

  @Test
  void anAttackerWithoutARecentSampleIsPushedInstead() {
    Hindsight ability = hindsight(1);
    FakeLiving mob = shield.zombie(0.5D, FAR);
    shield.shield();
    shield.bench.player.setBlocking(true);
    ability.onTick();
    now += ability.getConfig().historyMillis + ability.getConfig().sampleToleranceMillis + 1L;
    move(mob, NEAR);
    lower();

    shield.struck(mob, 6D);
    shield.bench.advance(1);

    assertThat(mob.location().z()).isCloseTo(NEAR, within(0.01D));
    assertThat(mob.velocity().z()).isCloseTo(3D / 2.2D, within(0.05D));
  }

  @Test
  void aHitWhileTheShieldIsUpIsNotRewound() {
    Hindsight ability = hindsight(1);
    FakeLiving mob = shield.zombie(0.5D, FAR);
    guardThenLower(ability, mob);
    shield.shield();
    shield.bench.player.setBlocking(true);
    shield.bench.player.setHealth(10D);

    shield.struck(mob, 6D);
    shield.bench.advance(30);

    assertThat(mob.location().z()).isCloseTo(NEAR, within(0.01D));
    assertThat(shield.bench.player.health()).isEqualTo(10D);
  }

  @Test
  void aSecondHitInsideTheCooldownIsNotRewound() {
    Hindsight ability = hindsight(1);
    FakeLiving mob = shield.zombie(0.5D, FAR);
    shield.bench.player.setHealth(10D);
    guardThenLower(ability, mob);
    shield.struck(mob, 6D);
    shield.bench.advance(25);
    move(mob, NEAR);
    lower();

    shield.struck(mob, 6D);
    shield.bench.advance(25);

    assertThat(mob.location().z()).isCloseTo(NEAR, within(0.01D));
    assertThat(shield.bench.player.health()).isCloseTo(16D, within(0.01D));
    assertThat(ability.cooldownMillis(1)).isEqualTo(10_000L);
    assertThat(ability.cooldownMillis(3)).isEqualTo(6_000L);
  }

  @Test
  void aFarmedAttackerRewindsNothing() {
    Hindsight ability = hindsight(1);
    FakeLiving mob = shield.zombie(0.5D, FAR);
    MobOrigin.record(mob, CreatureSpawnEvent.Reason.SPAWNER);
    shield.bench.player.setHealth(10D);
    guardThenLower(ability, mob);

    shield.struck(mob, 6D);
    shield.bench.advance(30);

    assertThat(mob.location().z()).isCloseTo(NEAR, within(0.01D));
    assertThat(shield.bench.player.health()).isEqualTo(10D);
  }

  @Test
  void aPlayerAttackerIsPushedBackNotMoved() {
    Hindsight ability = hindsight(1);
    FakePlayer foe = shield.bench.platform.player("Foe", 0.5D, SignatureBench.Y, NEAR);
    shield.bench.player.setHealth(10D);
    guardThenLower(ability, shield.zombie(0.5D, FAR));

    shield.struck(foe, 6D);
    shield.bench.advance(1);

    assertThat(foe.location().z()).isCloseTo(NEAR, within(0.01D));
    assertThat(foe.velocity().z()).isCloseTo(3D / 2.2D, within(0.05D));
    assertThat(shield.bench.player.health()).isCloseTo(10D, within(0.01D));
    shield.bench.advance(20);
    assertThat(shield.bench.player.health()).isCloseTo(16D, within(0.01D));
  }

  @Test
  void aRefusedSpotFallsBackToAPush() {
    Hindsight ability = hindsight(1);
    FakeLiving mob = shield.zombie(0.5D, FAR);
    shield.bench.player.setHealth(10D);
    Protector claim = new Protector() {
      @Override
      public String name() {
        return "claims";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
        return check != ProtectionCheck.REGION || location == null || location.z() < 4D;
      }
    };
    AdaptApi.protection().register(claim);
    try {
      guardThenLower(ability, mob);
      shield.struck(mob, 6D);
      shield.bench.advance(1);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(mob.location().z()).isCloseTo(NEAR, within(0.01D));
    assertThat(mob.velocity().z()).isCloseTo(3D / 2.2D, within(0.05D));
  }
}
