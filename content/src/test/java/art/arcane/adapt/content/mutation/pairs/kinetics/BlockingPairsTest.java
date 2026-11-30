package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Blocking: Shield Comet, Shielded Charge and Dead Zone Guard. */
class BlockingPairsTest {
  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "blocking", SkillBlocking.class);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void shieldCometBashesTheTargetAndSoftensTheLanding() {
    k.learn(AbilitySlot.FIRST, 1, ShieldComet.class);
    k.bench.upgrade("kinetics", Comet.class, 1);
    k.holdMace();
    k.bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    FakeLiving zombie = k.zombie(1.5D, 0.5D);

    k.smash(zombie, 4F);
    EntityDamageByEntityEvent hit = k.bench.kit.hit(k.bench.player, zombie, 10D, false);
    EntityDamageEvent fall = k.bench.adapt.post(new EntityDamageEvent(k.bench.player, DamageCause.FALL, Id.minecraft("fall"),
        6D, FinalDamage.IDENTITY));

    assertThat(hit.damage()).isCloseTo(11.5D, within(1.0E-9D));
    assertThat(fall.isCancelled() || fall.damage() <= 3D + 1.0E-9D).isTrue();
  }

  @Test
  void shieldCometNeedsAShield() {
    k.learn(AbilitySlot.FIRST, 1, ShieldComet.class);
    k.bench.upgrade("kinetics", Comet.class, 1);
    k.holdMace();
    FakeLiving zombie = k.zombie(1.5D, 0.5D);

    k.smash(zombie, 4F);

    assertThat(k.bench.kit.hit(k.bench.player, zombie, 10D, false).damage()).isEqualTo(10D);
  }

  @Test
  void shieldedChargeGivesBackTheSpeedTheShieldTakes() {
    k.learn(AbilitySlot.SECOND, 1, ShieldedCharge.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.holdSpear();
    run(0.06D);
    double open = k.bench.kit.hit(k.bench.player, k.zombie(0.5D, 2.5D), 10D, false).damage();
    k.bench.player.setBlocking(true);
    run(0.06D);

    double shielded = k.bench.kit.hit(k.bench.player, k.zombie(0.5D, 2.5D), 10D, false).damage();

    assertThat(shielded).isGreaterThan(open * 1.3D);
  }

  @Test
  void shieldedChargeCountsAChargedSpearWithAShieldInTheOffHand() {
    k.learn(AbilitySlot.SECOND, 3, ShieldedCharge.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.holdSpear();
    run(0.06D);
    double open = k.bench.kit.hit(k.bench.player, k.zombie(0.5D, 2.5D), 10D, false).damage();
    k.bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("shield"), 1));
    k.bench.player.setActiveItem(k.bench.player.inventory().mainHand());
    k.bench.player.setHandRaised(true);
    run(0.06D);

    double shielded = k.bench.kit.hit(k.bench.player, k.zombie(0.5D, 2.5D), 10D, false).damage();

    assertThat(shielded).isGreaterThan(open * 1.3D);
  }

  @Test
  void shieldedChargeGlancesFrontalArrowsOffAChargedSpear() {
    k.learn(AbilitySlot.SECOND, 3, ShieldedCharge.class);
    k.holdSpear();
    k.bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("shield"), 1));
    k.bench.player.setActiveItem(k.bench.player.inventory().mainHand());
    k.bench.player.setHandRaised(true);
    run(0.06D);
    FakeProjectile arrow = k.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), k.bench.player.location().add(0D, 1D, 3D)));
    arrow.setVelocity(new Vec3(0D, 0D, -2D));

    EntityDamageByEntityEvent hit = k.bench.adapt.post(new EntityDamageByEntityEvent(k.bench.player, arrow, null,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));

    assertThat(hit.isCancelled()).isTrue();
  }

  @Test
  void deadZoneGuardThrowsBackTheNextHitAfterAShove() {
    k.learn(AbilitySlot.THIRD, 1, DeadZoneGuard.class);
    k.holdSpear();
    FakeLiving close = k.zombie(0.5D, 1.5D);
    FakeLiving far = k.zombie(0.5D, 6D);

    hitBy(close, 2D);
    EntityDamageByEntityEvent next = hitBy(far, 10D);

    assertThat(next.damage()).isCloseTo(7D, within(1.0E-9D));
    assertThat(far.damageTaken()).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void deadZoneGuardHasNothingWithoutAShove() {
    k.learn(AbilitySlot.THIRD, 1, DeadZoneGuard.class);
    k.holdSpear();

    assertThat(hitBy(k.zombie(0.5D, 6D), 10D).damage()).isEqualTo(10D);
  }

  private EntityDamageByEntityEvent hitBy(FakeLiving attacker, double damage) {
    return k.bench.adapt.post(new EntityDamageByEntityEvent(k.bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }

  private void run(double step) {
    Loc from = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, from, from.add(step, 0D, 0D)));
  }
}
