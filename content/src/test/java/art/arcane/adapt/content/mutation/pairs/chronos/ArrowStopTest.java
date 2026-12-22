package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.upgraded.Stormshot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.ChunkPos;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Ranged, first ability: a shot that hits you while you draw stops, and flies back at its shooter. */
class ArrowStopTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving skeleton;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillRanged.class));
    skeleton = bench.world.add(new FakeLiving(Id.minecraft("skeleton"), new Loc(bench.world, 20.5D, SignatureBench.Y, 0.5D)));
    skeleton.trait(EntityTrait.ENEMY);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anEnemyArrowThatHitsYouWhileDrawingStopsAndFliesBack() {
    bench.ability("chronos", "ranged", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("chronos", "ranged", AbilitySlot.FIRST, ArrowStop.class)).isNotNull();
    bench.upgrade("ranged", Stormshot.class, 2);
    draw(Id.minecraft("bow"));
    FakeProjectile arrow = arrow(0.5D, skeleton);

    assertThat(hit(arrow)).isTrue();
    assertThat(arrow.velocity().lengthSquared()).isZero();
    assertThat(arrow.hasGravity()).isFalse();
    bench.advance(25);

    assertThat(arrow.velocity().x()).isPositive();
    assertThat(arrow.hasGravity()).isTrue();
    assertThat(arrow.shooterId()).isEqualTo(bench.player.uuid());
    assertThat(arrow.pierceLevel()).isEqualTo(2);
  }

  @Test
  void aCrossbowBeingChargedCountsToo() {
    bench.ability("chronos", "ranged", AbilitySlot.FIRST, 1);
    draw(Id.minecraft("crossbow"));

    assertThat(hit(arrow(0.5D, skeleton))).isTrue();
  }

  @Test
  void theCaughtShotHangsInFrontOfYou() {
    bench.ability("chronos", "ranged", AbilitySlot.FIRST, 1);
    draw(Id.minecraft("bow"));
    FakeProjectile arrow = arrow(0.5D, skeleton);

    assertThat(hit(arrow)).isTrue();

    Loc eye = bench.player.eyeLocation();
    assertThat(arrow.location().distance(eye)).isCloseTo(0.7D, within(1.0E-6D));
    assertThat(arrow.location().x()).isGreaterThan(eye.x() + 0.6D);
  }

  @Test
  void theOtherEnemyShotsNearYouStopToo() {
    bench.ability("chronos", "ranged", AbilitySlot.FIRST, 1);
    draw(Id.minecraft("bow"));
    FakeProjectile struck = arrow(0.5D, skeleton);
    FakeProjectile airborne = arrow(4.5D, skeleton);

    assertThat(hit(struck)).isTrue();
    assertThat(airborne.velocity().lengthSquared()).isZero();
  }

  @Test
  void aHitWhileNotDrawingLandsNormally() {
    bench.ability("chronos", "ranged", AbilitySlot.FIRST, 1);
    bench.player.holding(new FakeItem(Id.minecraft("bow"), 1));
    FakeProjectile arrow = arrow(0.5D, skeleton);

    assertThat(hit(arrow)).isFalse();
    assertThat(arrow.velocity().lengthSquared()).isPositive();
    draw(Id.minecraft("bow"));
    assertThat(hit(arrow(0.5D, skeleton))).isTrue();
  }

  @Test
  void aHitWhileHoldingANonLauncherLandsNormally() {
    bench.ability("chronos", "ranged", AbilitySlot.FIRST, 1);
    draw(Id.minecraft("shield"));
    assertThat(hit(arrow(0.5D, skeleton))).isFalse();

    draw(Id.minecraft("cooked_beef"));
    assertThat(hit(arrow(0.5D, skeleton))).isFalse();
  }

  @Test
  void onCooldownTheNextHitLands() {
    bench.ability("chronos", "ranged", AbilitySlot.FIRST, 1);
    draw(Id.minecraft("bow"));
    assertThat(hit(arrow(0.5D, skeleton))).isTrue();
    bench.advance(25);

    FakeProjectile next = arrow(0.5D, skeleton);
    assertThat(hit(next)).isFalse();
    assertThat(next.velocity().lengthSquared()).isPositive();
  }

  @Test
  void yourOwnArrowHittingYouIsNotCaught() {
    bench.ability("chronos", "ranged", AbilitySlot.FIRST, 1);
    draw(Id.minecraft("bow"));

    assertThat(hit(arrow(0.5D, bench.player))).isFalse();
  }

  @Test
  void aShotHittingAnotherMobIsLeftAlone() {
    bench.ability("chronos", "ranged", AbilitySlot.FIRST, 1);
    draw(Id.minecraft("bow"));
    FakeLiving zombie = bench.world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D)));
    FakeProjectile arrow = arrow(2.5D, skeleton);

    ProjectileHitEvent event = new ProjectileHitEvent(arrow, zombie, null, null);
    bench.adapt.post(event);

    assertThat(event.isCancelled()).isFalse();
    assertThat(arrow.velocity().lengthSquared()).isPositive();
  }

  @Test
  void aSneakingClockClickNoLongerFreezesShots() {
    bench.ability("chronos", "ranged", AbilitySlot.FIRST, 3);
    FakeProjectile arrow = arrow(4.5D, skeleton);
    bench.player.holding(new FakeItem(RecallKitBench.CLOCK, 1));
    bench.player.setSneaking(true);

    assertThat(new RecallKitBench(bench).click(InteractAction.RIGHT_CLICK_AIR).useItem()).isNotEqualTo(UseResult.DENY);
    assertThat(arrow.velocity().lengthSquared()).isPositive();
  }

  @Test
  void yourOwnAndFarArrowsAreLeftFlying() {
    bench.ability("chronos", "ranged", AbilitySlot.FIRST, 1);
    draw(Id.minecraft("bow"));
    FakeProjectile own = arrow(3.5D, bench.player);
    FakeProjectile far = arrow(9.5D, skeleton);

    assertThat(hit(arrow(0.5D, skeleton))).isTrue();
    assertThat(own.velocity().lengthSquared()).isPositive();
    assertThat(far.velocity().lengthSquared()).isPositive();
  }

  @Test
  void theTopLevelReachesFarther() {
    bench.ability("chronos", "ranged", AbilitySlot.FIRST, 3);
    draw(Id.minecraft("bow"));
    FakeProjectile far = arrow(9.5D, skeleton);

    assertThat(hit(arrow(0.5D, skeleton))).isTrue();
    assertThat(far.velocity().lengthSquared()).isZero();
  }

  @Test
  void aShotSavedWhileFrozenFallsWhenItsChunkLoads() {
    bench.ability("chronos", "ranged", AbilitySlot.FIRST, 1);
    draw(Id.minecraft("bow"));
    FakeProjectile arrow = arrow(0.5D, skeleton);
    assertThat(hit(arrow)).isTrue();

    bench.adapt.post(new ChunkEntitiesEvent(bench.world, new ChunkPos(0, 0), ChunkEntitiesEvent.Phase.LOAD, List.of(arrow)));

    assertThat(arrow.hasGravity()).isTrue();
    assertThat(arrow.isPersistent()).isTrue();
  }

  @Test
  void frozenShotsResumeAtOnceWhenThePluginStops() {
    bench.ability("chronos", "ranged", AbilitySlot.FIRST, 1);
    ArrowStop stop = bench.handler("chronos", "ranged", AbilitySlot.FIRST, ArrowStop.class);
    draw(Id.minecraft("bow"));
    FakeProjectile arrow = arrow(4.5D, skeleton);
    assertThat(hit(arrow(0.5D, skeleton))).isTrue();

    bench.platform.scheduler().setRejectEntityTasks(true);
    stop.unregister();

    assertThat(arrow.hasGravity()).isTrue();
    assertThat(arrow.velocity().x()).isNegative();
  }

  private void draw(Id launcher) {
    FakeItem item = new FakeItem(launcher, 1);
    bench.player.holding(item);
    bench.player.setHandRaised(true);
    bench.player.setActiveItem(item);
  }

  private FakeProjectile arrow(double x, EntityRef shooter) {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(bench.world, x, SignatureBench.Y + 1D, 0.5D)));
    arrow.setShooter(shooter);
    arrow.setGravity(true);
    arrow.setVelocity(new Vec3(-1.5D, 0D, 0D));
    return arrow;
  }

  private boolean hit(FakeProjectile arrow) {
    ProjectileHitEvent event = new ProjectileHitEvent(arrow, bench.player, null, null);
    bench.adapt.post(event);
    return event.isCancelled();
  }
}
