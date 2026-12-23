package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.viewer.ViewerHost;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Blocking leading Chronos, first ability: Held Volley freezes blocked shots and returns them. */
class HeldVolleyTest {
  @TempDir
  Path data;

  private final ViewerHost viewers = mock(ViewerHost.class);
  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(TestPlatform.builder(data).viewers(viewers).build(), "chronos", SkillChronos.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void blockedShotsHangAndFlyBackWhenTheShieldDrops() {
    HeldVolley volley = shield.ability(AbilitySlot.FIRST, 1, HeldVolley.class);
    FakeProjectile arrow = shot("arrow", shield.zombie(0.5D, 8D));

    assertThat(blockedShot(arrow).isCancelled()).isTrue();
    shield.bench.advance(1);
    assertThat(arrow.isValid()).isTrue();
    assertThat(arrow.velocity().lengthSquared()).isZero();
    assertThat(arrow.hasGravity()).isFalse();

    shield.bench.player.setBlocking(false);
    volley.onTick();
    shield.bench.advance(1);

    assertThat(arrow.velocity().z()).isCloseTo(0.6D, within(0.001D));
    assertThat(arrow.shooter()).isSameAs(shield.bench.player);
  }

  @Test
  void aBystanderIsSentTheHeldArrowAgain() {
    shield.ability(AbilitySlot.FIRST, 1, HeldVolley.class);
    FakePlayer bystander = shield.bench.platform.player("Bystander", 6D, SignatureBench.Y, 0.5D);
    FakeProjectile arrow = shot("arrow", shield.zombie(0.5D, 8D));
    when(viewers.trackingPlayers(arrow)).thenReturn(List.of(shield.bench.player, bystander));
    when(viewers.canSee(bystander, arrow)).thenReturn(true);

    blockedShot(arrow);
    shield.bench.advance(2);

    verify(viewers).showEntity(bystander, arrow);
    verify(viewers, never()).hideEntity(shield.bench.player, arrow);
  }

  @Test
  void theFirstLevelHoldsThreeAndLetsTheRestThrough() {
    shield.ability(AbilitySlot.FIRST, 1, HeldVolley.class);
    FakeLiving archer = shield.zombie(0.5D, 8D);
    for (int volley = 0; volley < 3; volley++) {
      assertThat(blockedShot(shot("arrow", archer)).isCancelled()).isTrue();
    }

    assertThat(blockedShot(shot("arrow", archer)).isCancelled()).isFalse();
  }

  @Test
  void theTopLevelReturnsAtFullSpeed() {
    HeldVolley volley = shield.ability(AbilitySlot.FIRST, 3, HeldVolley.class);
    FakeProjectile arrow = shot("arrow", shield.zombie(0.5D, 8D));
    blockedShot(arrow);

    shield.bench.player.setBlocking(false);
    volley.onTick();
    shield.bench.advance(1);

    assertThat(arrow.velocity().z()).isCloseTo(1D, within(0.001D));
  }

  @Test
  void aDefenderWhoLeavesWhileHoldingLetsTheShotsGo() {
    shield.ability(AbilitySlot.FIRST, 1, HeldVolley.class);
    FakeProjectile arrow = shot("arrow", shield.zombie(0.5D, 8D));
    blockedShot(arrow);
    shield.bench.advance(1);

    shield.bench.adapt.post(new PlayerQuitEvent(shield.bench.player));
    shield.bench.advance(1);

    assertThat(arrow.hasGravity()).isTrue();
    assertThat(arrow.velocity().lengthSquared()).isPositive();
  }

  @Test
  void heldShotsFallAtOnceWhenThePluginStops() {
    HeldVolley volley = shield.ability(AbilitySlot.FIRST, 1, HeldVolley.class);
    FakeProjectile arrow = shot("arrow", shield.zombie(0.5D, 8D));
    blockedShot(arrow);
    shield.bench.advance(1);

    shield.bench.platform.scheduler().setRejectEntityTasks(true);
    volley.unregister();

    assertThat(arrow.hasGravity()).isTrue();
  }

  @Test
  void aShotSavedWhileHeldFallsWhenItsChunkLoads() {
    shield.ability(AbilitySlot.FIRST, 1, HeldVolley.class);
    FakeProjectile arrow = shot("arrow", shield.zombie(0.5D, 8D));
    blockedShot(arrow);
    shield.bench.advance(1);

    shield.bench.adapt.post(new ChunkEntitiesEvent(shield.bench.world, new ChunkPos(0, 0), ChunkEntitiesEvent.Phase.LOAD,
        List.of(arrow)));

    assertThat(arrow.hasGravity()).isTrue();
  }

  @Test
  void aReturnedTridentKeepsItsThrower() {
    HeldVolley volley = shield.ability(AbilitySlot.FIRST, 1, HeldVolley.class);
    FakeLiving drowned = shield.zombie(0.5D, 8D);
    FakeProjectile trident = shot("trident", drowned);
    blockedShot(trident);

    shield.bench.player.setBlocking(false);
    volley.onTick();
    shield.bench.advance(1);

    assertThat(trident.velocity().z()).isCloseTo(0.6D, within(0.001D));
    assertThat(trident.shooter()).isSameAs(drowned);
  }

  private FakeProjectile shot(String type, FakeLiving shooter) {
    FakeProjectile shot = shield.bench.world.add(new FakeProjectile(Id.minecraft(type),
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y + 1D, 1.5D)));
    shot.setShooter(shooter);
    shot.setVelocity(new Vec3(0, 0, -1));
    return shot;
  }

  /**
   * A shot the raised shield takes. As in the game, an arrow whose hit is cancelled bounces back at a tenth of its
   * speed and is discarded when it is left standing still.
   */
  private EntityDamageByEntityEvent blockedShot(FakeProjectile shot) {
    shield.shield();
    shield.bench.player.setBlocking(true);
    EntityDamageByEntityEvent hit = shield.bench.adapt.post(new EntityDamageByEntityEvent(shield.bench.player, shot,
        shot.shooter(), DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY, base -> base));
    if (hit.isCancelled()) {
      shot.setVelocity(shot.velocity().multiply(-0.1D));
      if (shot.velocity().lengthSquared() < 1.0E-7D) {
        shot.remove();
      }
    }
    return hit;
  }
}
