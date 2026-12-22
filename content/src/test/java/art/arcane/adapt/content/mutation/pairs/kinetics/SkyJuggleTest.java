package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Ranged, third ability: Sky Juggle. */
class SkyJuggleTest {
  private static final double ARROW = 5D;

  @TempDir
  Path data;

  private final Claim claim = new Claim();
  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "ranged", SkillRanged.class);
    AdaptApi.protection().register(claim);
  }

  @AfterEach
  void stop() {
    AdaptApi.protection().unregister(claim);
    k.close();
  }

  @Test
  void anArrowOnASmashThrownCreatureHitsHarderAndLiftsItAtLevelOne() {
    k.learn(AbilitySlot.THIRD, 1, SkyJuggle.class);
    FakeLiving thrown = thrown();

    EntityDamageByEntityEvent hit = shoot(thrown);

    assertThat(hit.damage()).isCloseTo(ARROW * 1.4D, within(1.0E-6D));
    assertThat(thrown.velocity().y()).isGreaterThan(0.35D);
  }

  @Test
  void theBonusGrowsWithTheLevel() {
    k.learn(AbilitySlot.THIRD, 3, SkyJuggle.class);
    FakeLiving thrown = thrown();

    assertThat(shoot(thrown).damage()).isCloseTo(ARROW * 1.8D, within(1.0E-6D));
  }

  @Test
  void aCreatureBackOnTheGroundGetsNoBonus() {
    k.learn(AbilitySlot.THIRD, 3, SkyJuggle.class);
    FakeLiving thrown = thrown();
    thrown.setOnGround(true);

    assertThat(shoot(thrown).damage()).isEqualTo(ARROW);
  }

  @Test
  void aCreatureNobodyThrewGetsNoBonus() {
    k.learn(AbilitySlot.THIRD, 3, SkyJuggle.class);
    FakeLiving zombie = k.zombie(2.5D, 0.5D);
    zombie.setOnGround(false);

    assertThat(shoot(zombie).damage()).isEqualTo(ARROW);
  }

  @Test
  void theMarkWindowClosesTwoSecondsAfterTheThrow() {
    k.learn(AbilitySlot.THIRD, 3, SkyJuggle.class);
    FakeLiving thrown = thrown();
    k.bench.advance(45);

    assertThat(shoot(thrown).damage()).isEqualTo(ARROW);
  }

  @Test
  void eachJuggleHitKeepsItUpButNeverPastFourSeconds() {
    k.learn(AbilitySlot.THIRD, 1, SkyJuggle.class);
    FakeLiving thrown = thrown();
    k.bench.advance(30);
    assertThat(shoot(thrown).damage()).isGreaterThan(ARROW);
    k.bench.advance(30);
    assertThat(shoot(thrown).damage()).isGreaterThan(ARROW);
    k.bench.advance(25);

    assertThat(shoot(thrown).damage()).isEqualTo(ARROW);
  }

  @Test
  void playersTakeTheBonusButAreNeverLifted() {
    k.learn(AbilitySlot.THIRD, 1, SkyJuggle.class);
    k.holdMace();
    FakePlayer rival = new FakePlayer("Rival", new Loc(k.bench.world, 2.5D, k.bench.player.location().y(), 0.5D));
    k.bench.world.add(rival);
    smash(rival);
    rival.setOnGround(false);

    EntityDamageByEntityEvent hit = shoot(rival);

    assertThat(hit.damage()).isCloseTo(ARROW * 1.4D, within(1.0E-6D));
    assertThat(rival.velocity().y()).isZero();
  }

  @Test
  void protectionBlocksTheBonus() {
    k.learn(AbilitySlot.THIRD, 3, SkyJuggle.class);
    FakeLiving thrown = thrown();
    claim.closed = true;

    assertThat(shoot(thrown).damage()).isEqualTo(ARROW);
  }

  private FakeLiving thrown() {
    k.holdMace();
    FakeLiving zombie = k.zombie(2.5D, 0.5D);
    k.smash(zombie, 4F);
    zombie.setOnGround(false);
    return zombie;
  }

  private void smash(LivingRef target) {
    k.bench.player.setFallDistance(4F);
    k.bench.adapt.post(new EntityAttemptSmashAttackEvent(k.bench.player, target,
        k.bench.player.inventory().mainHand(), true, UseResult.DEFAULT));
  }

  private EntityDamageByEntityEvent shoot(FakeEntity target) {
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), target.location());
    arrow.setShooter(k.bench.player);
    return k.bench.adapt.post(new EntityDamageByEntityEvent(target, arrow, k.bench.player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), ARROW, false, FinalDamage.IDENTITY));
  }

  /** A protector that refuses creature damage while closed, as a claim does. */
  private static final class Claim implements Protector {
    private volatile boolean closed;

    @Override
    public String name() {
      return "claim";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return !closed || (check != ProtectionCheck.PVE && check != ProtectionCheck.PVP);
    }
  }
}
