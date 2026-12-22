package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FallGuardTest {
  private static final long LONG = 60_000L;

  @TempDir
  Path data;

  private SignatureBench bench;
  private PairAbility<?> owner;
  private final FallGuard.Watch watch = new FallGuard.Watch();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class, SkillChronos.class));
    owner = SafeTeleportTest.owner(bench);
    FallGuard.clear();
  }

  @AfterEach
  void stop() {
    FallGuard.clear();
    bench.close();
  }

  @Test
  void aLaunchedFallLandsWithoutDamageAndTheNextFallHurts() {
    bench.player.setOnGround(true);
    FallGuard.arm(bench.player, owner, LONG, false);
    assertThat(FallGuard.launched(bench.player)).isTrue();

    move(false);
    move(true);

    assertThat(fall().isCancelled()).isTrue();
    bench.advance(1);
    assertThat(FallGuard.launched(bench.player)).isFalse();
    assertThat(fall().isCancelled()).isFalse();
  }

  @Test
  void aLandingWithoutDamageStillEndsTheGuardOneTickLater() {
    bench.player.setOnGround(true);
    FallGuard.arm(bench.player, owner, LONG, false);

    move(true);
    bench.advance(2);
    assertThat(FallGuard.launched(bench.player)).isTrue();

    move(false);
    move(true);
    bench.advance(1);

    assertThat(FallGuard.launched(bench.player)).isFalse();
    assertThat(fall().isCancelled()).isFalse();
  }

  @Test
  void keepFallDistanceKeepsTheSmashHeight() {
    bench.player.setFallDistance(9F);
    FallGuard.arm(bench.player, owner, LONG, true);
    assertThat(bench.player.fallDistance()).isEqualTo(9F);

    FallGuard.arm(bench.player, owner, LONG, false);
    assertThat(bench.player.fallDistance()).isZero();
  }

  @Test
  void theGuardEndsAfterItsTime() {
    FallGuard.arm(bench.player, owner, 0L, false);
    nextMilli();

    assertThat(FallGuard.launched(bench.player)).isFalse();
    assertThat(fall().isCancelled()).isFalse();
  }

  @Test
  void aZoneGuardsOnlyALandingInsideIt() {
    FallGuard.armNear(bench.player, owner, LONG, new Loc(bench.world, 20D, SignatureBench.Y, 0D), 3D);
    assertThat(FallGuard.launched(bench.player)).isFalse();

    assertThat(fall().isCancelled()).isFalse();
    bench.player.moveTo(new Loc(bench.world, 21D, SignatureBench.Y, 0D));
    assertThat(fall().isCancelled()).isTrue();
    assertThat(fall().isCancelled()).isFalse();
  }

  @Test
  void aWindChargeLaunchCountsButIsNotGuardedWhileOtherKnockbackNeverCounts() {
    FakeProjectile snowball = bench.world.add(new FakeProjectile(Id.minecraft("snowball"), bench.player.location()));
    EntityKnockbackEvent push = new EntityKnockbackEvent(bench.player, EntityKnockbackEvent.Cause.EXPLOSION, Vec3.UP);
    push.setSources(snowball, null);
    watch.on(push);
    assertThat(FallGuard.launched(bench.player)).isFalse();

    FakeProjectile charge = bench.world.add(new FakeProjectile(Id.minecraft("wind_charge"), bench.player.location()));
    EntityKnockbackEvent wind = new EntityKnockbackEvent(bench.player, EntityKnockbackEvent.Cause.EXPLOSION, Vec3.UP);
    wind.setSources(charge, bench.player);
    watch.on(wind);

    assertThat(FallGuard.launched(bench.player)).isTrue();
    assertThat(fall().isCancelled()).isFalse();
  }

  @Test
  void quittingDropsTheGuard() {
    FallGuard.arm(bench.player, owner, LONG, false);

    new PairStateCleanup(FallGuard::forget, FallGuard::clear).on(new PlayerQuitEvent(bench.player));

    assertThat(FallGuard.launched(bench.player)).isFalse();
  }

  private void move(boolean onGround) {
    bench.player.setOnGround(onGround);
    Loc at = bench.player.location();
    watch.on(new PlayerMoveEvent(bench.player, at, at.add(0D, onGround ? -1D : 1D, 0D)));
  }

  private EntityDamageEvent fall() {
    EntityDamageEvent e = new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"), 6D, null);
    watch.on(e);
    return e;
  }

  private static void nextMilli() {
    long now = AdaptApi.clock().millis();
    while (AdaptApi.clock().millis() <= now) {
      Thread.onSpinWait();
    }
  }
}
