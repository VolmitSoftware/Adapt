package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Seaborne leading Golemancy, second ability: Riptide Muster sends your golems to the creature your trident hit. */
class RiptideMusterTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillGolemancy.class, "golemancy");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aTridentHitSurgesGolemsInRangeToTheTargetAndOrdersTheAttack() {
    learn(1);
    SeaMob raider = sea.monster(10D);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob near = fleet.golem(GolemBody.IRON, -3D, 0.5D);
      SeaMob far = fleet.golem(GolemBody.IRON, -20D, 0.5D);

      hit(raider);

      assertThat(near.velocity().y()).isPositive();
      assertThat(far.velocity().y()).isPositive();
      assertThat(near.velocity().x()).isPositive();
      verify(fleet.brain(near)).command(eq(raider), anyLong());
      verify(fleet.brain(far)).command(eq(raider), anyLong());
      assertThat(sea.bench.ready(handler())).isFalse();
    }
  }

  @Test
  void theSurgeTakesAboutOneSecondBeforeTheGolemLands() {
    learn(1);
    SeaMob raider = sea.monster(10D);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob golem = fleet.golem(GolemBody.IRON, -3D, 0.5D);

      hit(raider);
      double rise = golem.velocity().y();
      double speed = golem.velocity().x();
      double airTicks = 2D * rise / 0.08D;

      assertThat(airTicks).isBetween(18D, 22D);
      assertThat(speed * airTicks).isGreaterThan(10D);
    }
  }

  @Test
  void golemsOutOfRangeStayUntilALevelReachesThem() {
    learn(1);
    SeaMob raider = sea.monster(10D);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob golem = fleet.golem(GolemBody.IRON, -30D, 0.5D);

      hit(raider);

      assertThat(golem.velocity().y()).isZero();
      verify(fleet.brain(golem), never()).command(any(), anyLong());
      assertThat(sea.bench.ready(handler())).isTrue();
    }
    sea.close();
    start();
    learn(2);
    SeaMob again = sea.monster(10D);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob golem = fleet.golem(GolemBody.IRON, -30D, 0.5D);

      hit(again);

      assertThat(golem.velocity().y()).isPositive();
    }
  }

  @Test
  void theCooldownBlocksTheNextMusterAndShortensWithLevel() {
    learn(1);
    SeaMob raider = sea.monster(10D);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob golem = fleet.golem(GolemBody.IRON, -3D, 0.5D);
      hit(raider);
      golem.setVelocity(Vec3.ZERO);

      hit(raider);

      assertThat(golem.velocity().y()).isZero();
      assertThat(handler().cooldownMillis(1)).isEqualTo(12_000L);
      assertThat(handler().cooldownMillis(2)).isEqualTo(10_000L);
      assertThat(handler().cooldownMillis(3)).isEqualTo(8_000L);
    }
  }

  @Test
  void aLandingTheOwnerMayNotUseIsRefused() {
    learn(3);
    SeaMob raider = sea.monster(10D);
    Protector deny = new DenyBeyond(sea.bench.player.location(), 6D);
    AdaptApi.protection().register(deny);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob golem = fleet.golem(GolemBody.IRON, -3D, 0.5D);

      hit(raider);

      assertThat(golem.velocity().y()).isZero();
      verify(fleet.brain(golem), never()).command(any(), anyLong());
      assertThat(sea.bench.ready(handler())).isTrue();
    } finally {
      AdaptApi.protection().unregister(deny);
    }
  }

  @Test
  void onlyYourOwnCombatGolemsAreMoved() {
    learn(1);
    SeaMob raider = sea.monster(10D);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob stranger = fleet.stranger(GolemBody.IRON, -3D, 0.5D);
      SeaMob copper = fleet.golem(GolemBody.COPPER, -4D, 0.5D);
      SeaMob own = fleet.golem(GolemBody.IRON, -5D, 0.5D);

      hit(raider);

      assertThat(stranger.velocity().y()).isZero();
      assertThat(copper.velocity().y()).isZero();
      assertThat(own.velocity().y()).isPositive();
    }
  }

  @Test
  void theLandingShovesMobsAsideButNeverPlayers() {
    learn(1);
    SeaMob raider = sea.monster(10D);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob golem = fleet.golem(GolemBody.IRON, -3D, 0.5D);
      SeaMob bystander = sea.monster(-2D);
      FakePlayer rival = sea.bench.platform.player("Rival", -1.5D, SignatureBench.Y, 1.5D);
      sea.bench.adapt.join(rival);

      hit(raider);
      sea.bench.advance(85);

      assertThat(golem.velocity().y()).isPositive();
      assertThat(bystander.velocity().y()).isPositive();
      assertThat(rival.velocity().y()).isZero();
    }
  }

  @Test
  void withoutAnyGolemTheHitMustersNothingAndTheAbilityStaysReady() {
    learn(1);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob raider = sea.monster(10D);

      hit(raider);

      assertThat(sea.bench.ready(handler())).isTrue();
    }
  }

  private void hit(FakeLiving target) {
    FakeProjectile trident = sea.throwTrident();
    sea.tridentHit(trident, target, 8D);
  }

  private RiptideMuster handler() {
    return sea.bench.handler("seaborne", "golemancy", AbilitySlot.SECOND, RiptideMuster.class);
  }

  private void learn(int level) {
    sea.ability(AbilitySlot.SECOND, level, RiptideMuster.class);
  }

  /** Refuses region checks farther than {@code radius} from a centre. */
  private record DenyBeyond(Loc centre, double radius) implements Protector {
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
      return check != ProtectionCheck.REGION || location == null || location.distanceSquared(centre) <= radius * radius;
    }
  }
}
