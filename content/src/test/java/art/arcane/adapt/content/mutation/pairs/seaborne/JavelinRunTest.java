package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.pairs.agility.AgilityMoves;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Seaborne leading Agility, second ability: Javelin Run boosts a trident thrown on the move. */
class JavelinRunTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillAgility.class, "agility");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aThrowRightAfterAWallJumpHitsHarderAndFliesFasterAndFlatter() {
    learn(1);
    FakeLiving zombie = sea.zombie(4D);
    wallJump();
    assertThat(AgilityMoves.movedWithin(sea.bench.player, 1_500L, AgilityMoves.MoveKind.WALL_JUMP)).isTrue();

    FakeProjectile trident = sea.throwTrident();
    EntityDamageByEntityEvent hit = sea.tridentHit(trident, zombie, 8D);

    assertThat(trident.velocity().x()).isCloseTo(3D, within(1.0E-9D));
    assertThat(trident.gravityScale()).isEqualTo(0.5D);
    assertThat(hit.damage()).isCloseTo(8D * 1.3D, within(1.0E-9D));
  }

  @Test
  void theTopLevelHitsHarderStill() {
    learn(3);
    FakeLiving zombie = sea.zombie(4D);
    dash();

    EntityDamageByEntityEvent hit = sea.tridentHit(sea.throwTrident(), zombie, 8D);

    assertThat(hit.damage()).isCloseTo(8D * 1.75D, within(1.0E-9D));
  }

  @Test
  void aStandingThrowGetsNoBonus() {
    learn(3);
    FakeLiving zombie = sea.zombie(4D);

    FakeProjectile trident = sea.throwTrident();
    EntityDamageByEntityEvent hit = sea.tridentHit(trident, zombie, 8D);

    assertThat(hit.damage()).isEqualTo(8D);
    assertThat(trident.velocity().x()).isEqualTo(2D);
    assertThat(trident.gravityScale()).isEqualTo(1D);
  }

  @Test
  void aTopLevelThrowPiercesOneMob() {
    learn(3);
    FakeLiving first = sea.zombie(3D);
    FakeLiving second = sea.zombie(5D);
    FakeLiving third = sea.zombie(7D);
    dash();
    FakeProjectile trident = sea.throwTrident();

    ProjectileHitEvent through = sea.bench.adapt.post(new ProjectileHitEvent(trident, first, null, null));
    sea.bench.advance(2);
    EntityDamageByEntityEvent stopped = sea.tridentHit(trident, second, 8D);
    ProjectileHitEvent after = sea.bench.adapt.post(new ProjectileHitEvent(trident, third, null, null));

    assertThat(through.isCancelled()).isTrue();
    assertThat(first.damageTaken()).isCloseTo(8D * 1.75D, within(1.0E-9D));
    assertThat(stopped.damage()).isCloseTo(8D * 1.75D, within(1.0E-9D));
    assertThat(after.isCancelled()).isFalse();
  }

  @Test
  void aLowerLevelThrowDoesNotPierce() {
    learn(2);
    FakeLiving first = sea.zombie(3D);
    dash();
    FakeProjectile trident = sea.throwTrident();

    ProjectileHitEvent hit = sea.bench.adapt.post(new ProjectileHitEvent(trident, first, null, null));

    assertThat(hit.isCancelled()).isFalse();
  }

  @Test
  void aKillRestoresOneAirDashChargeButNotAboveTheCap() {
    Skyrunner sky = learn(1);
    FakeLiving zombie = sea.zombie(4D);
    dash();
    int full = sky.getMidAirCharges(1);
    assertThat(sky.charges.get(sea.bench.player.uuid())).isEqualTo(full - 1);

    FakeProjectile trident = sea.throwTrident();
    sea.tridentHit(trident, zombie, 8D);
    die(zombie, trident);

    assertThat(sky.charges.get(sea.bench.player.uuid())).isEqualTo(full);
    FakeLiving another = sea.zombie(5D);
    FakeProjectile again = sea.throwTrident();
    sea.tridentHit(again, another, 8D);
    die(another, again);
    assertThat(sky.charges.get(sea.bench.player.uuid())).isEqualTo(full);
  }

  @Test
  void aFarmedMobKillRestoresNothing() {
    Skyrunner sky = learn(1);
    FakeLiving zombie = sea.zombie(4D);
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);
    dash();
    int left = sky.charges.get(sea.bench.player.uuid());

    FakeProjectile trident = sea.throwTrident();
    sea.tridentHit(trident, zombie, 8D);
    die(zombie, trident);

    assertThat(sky.charges.get(sea.bench.player.uuid())).isEqualTo(left);
  }

  private Skyrunner learn(int level) {
    sea.ability(AbilitySlot.SECOND, level, JavelinRun.class);
    return sea.bench.upgrade("agility", Skyrunner.class, 1);
  }

  private void die(FakeLiving victim, FakeProjectile trident) {
    sea.bench.adapt.post(new EntityDeathEvent(victim, sea.bench.player, trident, sea.bench.player, DamageCause.PROJECTILE,
        List.of(), 0));
  }

  /** A Skyrunner air dash from a fresh airtime; the player stays in the air. */
  private void dash() {
    sea.bench.player.setOnGround(true);
    move();
    sea.bench.player.setOnGround(false);
    move();
    sea.bench.adapt.post(new PlayerInteractEvent(sea.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    sea.bench.player.setVelocity(Vec3.ZERO);
    sea.bench.advance(2);
  }

  /** A Skyrunner wall latch and kick off a stone wall beside the player. */
  private void wallJump() {
    sea.bench.world.set(new BlockPos(-1, SignatureBench.Y, 0), FakeBlockState.of("stone"));
    sea.bench.player.setOnGround(true);
    move();
    sea.bench.player.setOnGround(false);
    move();
    sea.bench.player.setSneaking(true);
    sea.bench.adapt.post(new PlayerToggleSneakEvent(sea.bench.player, true));
    sea.bench.player.setSneaking(false);
    sea.bench.adapt.post(new PlayerToggleSneakEvent(sea.bench.player, false));
    sea.bench.advance(2);
  }

  private void move() {
    Loc at = sea.bench.player.location();
    sea.bench.adapt.post(new PlayerMoveEvent(sea.bench.player, at, at));
  }
}
