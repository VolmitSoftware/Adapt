package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.mutation.pairs.Roots;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Kinetics leading Blocking, second ability: Shielded Charge. */
class ShieldedChargeTest {
  @TempDir
  Path data;

  private KineticsBench k;
  private final List<FakeLiving> mobs = new ArrayList<>();

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "blocking", SkillBlocking.class);
    k.holdSpear();
    k.bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    k.bench.player.setSprinting(true);
  }

  @AfterEach
  void stop() {
    for (FakeLiving mob : mobs) {
      Roots.release(mob);
    }
    k.close();
  }

  @Test
  void theFirstFrontalArrowGoesBackAndTheNextInTheCooldownHits() {
    k.learn(AbilitySlot.SECOND, 1, ShieldedCharge.class);
    FakeLiving shooter = k.zombie(0.5D, 9D);
    FakeProjectile first = shot("arrow", shooter);
    FakeProjectile second = shot("arrow", shooter);

    try (KineticsCueSpy spy = new KineticsCueSpy()) {
      assertThat(hitBy(first).isCancelled()).isTrue();
      assertThat(hitBy(second).isCancelled()).isFalse();
      k.bench.advance(2);
      assertThat(spy.named("shielded_charge")).anyMatch((KineticsCueSpy.Sent sent) -> sent.args().integer("phase", -1) == 0);
    }
    assertThat(first.shooter()).isSameAs(k.bench.player);
    assertThat(BlockingMirror.reflected(first)).isTrue();
    assertThat(k.bench.player.isBlocking()).isFalse();
  }

  @Test
  void aReflectWearsTheShieldAsABlockWould() {
    k.learn(AbilitySlot.SECOND, 1, ShieldedCharge.class);

    hitBy(shot("arrow", k.zombie(0.5D, 9D)));

    assertThat(k.bench.player.inventory().offHand().damage()).isEqualTo(4);
  }

  @Test
  void oneCooldownCoversArrowsAndTridents() {
    k.learn(AbilitySlot.SECOND, 2, ShieldedCharge.class);
    FakeLiving shooter = k.zombie(0.5D, 9D);

    assertThat(hitBy(shot("arrow", shooter)).isCancelled()).isTrue();
    assertThat(hitBy(shot("trident", shooter)).isCancelled()).isFalse();
  }

  @Test
  void tridentsComeBackFromLevelTwoOnly() {
    k.learn(AbilitySlot.SECOND, 1, ShieldedCharge.class);

    assertThat(hitBy(shot("trident", k.zombie(0.5D, 9D))).isCancelled()).isFalse();
  }

  @Test
  void levelTwoSendsATridentBack() {
    k.learn(AbilitySlot.SECOND, 2, ShieldedCharge.class);

    assertThat(hitBy(shot("trident", k.zombie(0.5D, 9D))).isCancelled()).isTrue();
  }

  @Test
  void noSprintNoReflect() {
    k.learn(AbilitySlot.SECOND, 3, ShieldedCharge.class);
    k.bench.player.setSprinting(false);

    assertThat(hitBy(shot("arrow", k.zombie(0.5D, 9D))).isCancelled()).isFalse();
  }

  @Test
  void aShotFromBehindLands() {
    k.learn(AbilitySlot.SECOND, 3, ShieldedCharge.class);
    FakeLiving shooter = k.zombie(0.5D, -9D);
    FakeProjectile arrow = k.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        k.bench.player.location().add(0D, 1D, -2D)));
    arrow.setShooter(shooter);
    arrow.setVelocity(new Vec3(0D, 0D, 2D));

    assertThat(hitBy(arrow).isCancelled()).isFalse();
  }

  @Test
  void theFirstCreatureRunIntoIsKnockedDownOncePerCharge() {
    k.learn(AbilitySlot.SECOND, 1, ShieldedCharge.class);
    FakeMob first = mob(0.5D, 1.6D);

    run();
    FakeMob second = mob(0.5D, 1.6D);
    run();

    assertThat(first.velocity().lengthSquared()).isGreaterThan(0D);
    assertThat(first.isAware()).isFalse();
    assertThat(second.velocity().lengthSquared()).isZero();

    k.bench.player.setSprinting(false);
    run();
    k.bench.player.setSprinting(true);
    first.setVelocity(Vec3.ZERO);
    run();
    assertThat(first.velocity().lengthSquared() + second.velocity().lengthSquared()).isGreaterThan(0D);
  }

  @Test
  void theTopLevelThrowsFarther() {
    k.learn(AbilitySlot.SECOND, 1, ShieldedCharge.class);
    FakeMob low = mob(0.5D, 1.6D);
    run();
    double lowSpeed = low.velocity().withY(0D).length();
    k.close();

    k = new KineticsBench(data.resolve("top"), "blocking", SkillBlocking.class);
    k.holdSpear();
    k.bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    k.bench.player.setSprinting(true);
    k.learn(AbilitySlot.SECOND, 3, ShieldedCharge.class);
    FakeMob high = mob(0.5D, 1.6D);
    run();

    assertThat(high.velocity().withY(0D).length()).isGreaterThan(lowSpeed * 1.5D);
  }

  private FakeMob mob(double x, double z) {
    FakeMob mob = k.bench.world.add(new FakeMob(Id.minecraft("zombie"), new Loc(k.bench.world, x, SignatureBench.Y, z)));
    mobs.add(mob);
    return mob;
  }

  private void run() {
    Loc from = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, from, from.add(0D, 0D, 0.3D)));
  }

  private FakeProjectile shot(String type, FakeLiving shooter) {
    FakeProjectile shot = k.bench.world.add(new FakeProjectile(Id.minecraft(type), k.bench.player.location().add(0D, 1D, 2D)));
    shot.setShooter(shooter);
    shot.setVelocity(new Vec3(0D, 0D, -2D));
    return shot;
  }

  private EntityDamageByEntityEvent hitBy(FakeProjectile shot) {
    return k.bench.adapt.post(new EntityDamageByEntityEvent(k.bench.player, shot, shot.shooter(), DamageCause.PROJECTILE,
        Id.minecraft(shot.type().path()), 4D, false, FinalDamage.IDENTITY));
  }
}
