package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.FallGuard;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Ranged, second ability: Tether Shot. */
class TetherShotTest {
  private static final double HIT = 6D;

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
  void anArrowedCreatureIsPulledOntoAtLevelOne() {
    k.learn(AbilitySlot.SECOND, 1, TetherShot.class);
    FakeLiving prey = k.zombie(0.5D, 20.5D);
    try (KineticsCueSpy spy = new KineticsCueSpy()) {
      shoot(prey);
      use();

      assertThat(k.bench.player.velocity().z()).isPositive();
      assertThat(k.bench.player.velocity().y()).isPositive();
      assertThat(FallGuard.launched(k.bench.player)).isTrue();
      assertThat(spy.named("tether_shot")).anyMatch((KineticsCueSpy.Sent sent) -> sent.args().integer("phase", -1) == TetherShot.PHASE_MARK);
      assertThat(spy.named("tether_shot")).anyMatch((KineticsCueSpy.Sent sent) -> sent.args().integer("phase", -1) == TetherShot.PHASE_PULL);
    }
  }

  @Test
  void levelOneCannotReachTwentyEightBlocks() {
    k.learn(AbilitySlot.SECOND, 1, TetherShot.class);
    FakeLiving far = k.zombie(0.5D, 28.5D);
    shoot(far);
    use();

    assertThat(k.bench.player.velocity().lengthSquared()).isZero();
  }

  @Test
  void levelTwoReachesTwentyEightBlocks() {
    k.learn(AbilitySlot.SECOND, 2, TetherShot.class);
    FakeLiving far = k.zombie(0.5D, 28.5D);
    shoot(far);
    use();

    assertThat(k.bench.player.velocity().z()).isPositive();
  }

  @Test
  void theLandingBlowCountsAsTheLevelsFall() {
    k.learn(AbilitySlot.SECOND, 3, TetherShot.class);
    FakeLiving prey = k.zombie(0.5D, 12.5D);
    shoot(prey);
    use();
    k.bench.player.setFallDistance(0F);
    EntityDamageByEntityEvent hit = k.bench.adapt.post(k.damage(prey, "player_attack", HIT));

    assertThat(hit.damage()).isCloseTo(HIT + MaceSmash.bonus(10D, 0), within(1.0E-6D));
  }

  @Test
  void aLandingInsideAClaimIsRefusedAndKeepsTheCooldown() {
    k.learn(AbilitySlot.SECOND, 1, TetherShot.class);
    FakeLiving prey = k.zombie(0.5D, 12.5D);
    shoot(prey);
    claim.close(6D);
    use();
    assertThat(k.bench.player.velocity().lengthSquared()).isZero();

    prey.moveTo(prey.location().add(0D, 0D, -8D));
    use();
    assertThat(k.bench.player.velocity().z()).isPositive();
  }

  @Test
  void aTargetThatRunsIntoAClaimEndsTheArcAtItsEdge() {
    k.learn(AbilitySlot.SECOND, 1, TetherShot.class);
    FakeLiving prey = k.zombie(0.5D, 12.5D);
    shoot(prey);
    use();
    claim.close(0.6D);
    k.bench.advance(2);

    Vec3 velocity = k.bench.player.velocity();
    assertThat(velocity.x()).isZero();
    assertThat(velocity.z()).isZero();
  }

  @Test
  void aTargetThatDiesMidPullEndsAsAHarmlessLanding() {
    k.learn(AbilitySlot.SECOND, 2, TetherShot.class);
    FakeLiving prey = k.zombie(0.5D, 12.5D);
    shoot(prey);
    use();
    prey.setDead(true);
    k.bench.advance(3);

    assertThat(k.bench.player.velocity().z()).isPositive();
    land();
    assertThat(fall().isCancelled()).isTrue();
  }

  @Test
  void aMissedSmashStillLandsWithoutFallDamage() {
    k.learn(AbilitySlot.SECOND, 1, TetherShot.class);
    FakeLiving prey = k.zombie(0.5D, 12.5D);
    shoot(prey);
    use();
    prey.moveTo(prey.location().add(8D, 0D, 0D));
    k.bench.advance(3);
    land();

    assertThat(fall().isCancelled()).isTrue();
  }

  @Test
  void theMarkRunsOutAfterThreeSeconds() {
    k.learn(AbilitySlot.SECOND, 3, TetherShot.class);
    FakeLiving prey = k.zombie(0.5D, 12.5D);
    shoot(prey);
    k.bench.advance(61);
    use();

    assertThat(k.bench.player.velocity().lengthSquared()).isZero();
  }

  @Test
  void theCooldownHoldsTheNextPull() {
    k.learn(AbilitySlot.SECOND, 1, TetherShot.class);
    FakeLiving prey = k.zombie(0.5D, 12.5D);
    shoot(prey);
    use();
    land();
    k.bench.advance(2);
    k.bench.player.setVelocity(Vec3.ZERO);
    shoot(prey);
    use();

    assertThat(k.bench.player.velocity().lengthSquared()).isZero();
  }

  @Test
  void aShotWithoutAMaceInHandPullsNothing() {
    k.learn(AbilitySlot.SECOND, 3, TetherShot.class);
    FakeLiving prey = k.zombie(0.5D, 12.5D);
    shoot(prey);
    k.holdSpear();
    k.bench.adapt.post(new PlayerInteractEvent(k.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        k.bench.player.inventory().mainHand(), null, null, null, null, null));

    assertThat(k.bench.player.velocity().lengthSquared()).isZero();
  }

  private void shoot(FakeLiving prey) {
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), prey.location());
    arrow.setShooter(k.bench.player);
    k.bench.adapt.post(new ProjectileHitEvent(arrow, prey, null, null));
  }

  private void use() {
    k.holdMace();
    k.bench.player.setOnGround(true);
    k.bench.adapt.post(new PlayerInteractEvent(k.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        k.bench.player.inventory().mainHand(), null, null, null, null, null));
  }

  private void land() {
    Loc at = k.bench.player.location();
    k.bench.player.setOnGround(false);
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, at, at.add(0D, 1D, 0D)));
    k.bench.player.setOnGround(true);
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, at, at.add(0D, -1D, 0D)));
  }

  private EntityDamageEvent fall() {
    return k.bench.adapt.post(new EntityDamageEvent(k.bench.player, DamageCause.FALL, Id.minecraft("fall"), 6D, null));
  }

  /** A protector that refuses entry and interaction from {@code edge} on along z once closed, as a claim does. */
  private static final class Claim implements Protector {
    private volatile double edge = Double.MAX_VALUE;

    void close(double z) {
      edge = z;
    }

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
      return location == null || location.z() < edge || check == ProtectionCheck.PVE || check == ProtectionCheck.PVP;
    }
  }
}
