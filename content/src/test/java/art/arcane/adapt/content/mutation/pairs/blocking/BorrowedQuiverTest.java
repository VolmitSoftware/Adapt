package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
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

/** Blocking leading Ranged, third ability: Borrowed Quiver holds blocked arrows and looses them in a fan. */
class BorrowedQuiverTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "ranged", SkillRanged.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aBlockedArrowIsCaughtInTheShield() {
    BorrowedQuiver quiver = shield.ability(AbilitySlot.THIRD, 1, BorrowedQuiver.class);
    FakeProjectile arrow = shot(shield.zombie(0.5D, 8D));

    blockedShot(arrow);

    assertThat(arrow.isValid()).isFalse();
    assertThat(quiver.held(shield.bench.player)).isEqualTo(1);
  }

  @Test
  void theShieldHoldsSixAtTheFirstLevel() {
    BorrowedQuiver quiver = shield.ability(AbilitySlot.THIRD, 1, BorrowedQuiver.class);
    FakeLiving archer = shield.zombie(0.5D, 8D);

    for (int i = 0; i < 8; i++) {
      blockedShot(shot(archer));
    }

    assertThat(quiver.held(shield.bench.player)).isEqualTo(6);
  }

  @Test
  void theShieldHoldsTwelveAtTheTopLevel() {
    BorrowedQuiver quiver = shield.ability(AbilitySlot.THIRD, 3, BorrowedQuiver.class);
    FakeLiving archer = shield.zombie(0.5D, 8D);

    for (int i = 0; i < 14; i++) {
      blockedShot(shot(archer));
    }

    assertThat(quiver.held(shield.bench.player)).isEqualTo(12);
  }

  @Test
  void aFullDrawLoosesEveryHeldArrowWithYoursInAFan() {
    BorrowedQuiver quiver = shield.ability(AbilitySlot.THIRD, 2, BorrowedQuiver.class);
    FakeLiving archer = shield.zombie(0.5D, 8D);
    for (int i = 0; i < 6; i++) {
      blockedShot(shot(archer));
    }

    FakeProjectile mine = loose(1F);

    List<FakeProjectile> extras = shield.bench.player.launched();
    assertThat(extras).hasSize(6);
    for (FakeProjectile extra : extras) {
      assertThat(extra.pickupRule()).isEqualTo(ArrowPickup.DISALLOWED);
      assertThat(extra.damage()).isCloseTo(mine.damage(), within(0.001D));
      assertThat(Math.abs(Math.toDegrees(Math.atan2(extra.velocity().x(), extra.velocity().z())))).isLessThanOrEqualTo(10.001D);
    }
    assertThat(extras.stream().map((FakeProjectile extra) -> extra.velocity().x()).distinct().count()).isEqualTo(6L);
    assertThat(quiver.held(shield.bench.player)).isZero();
  }

  @Test
  void aWeakDrawKeepsTheArrowsHeld() {
    BorrowedQuiver quiver = shield.ability(AbilitySlot.THIRD, 1, BorrowedQuiver.class);
    blockedShot(shot(shield.zombie(0.5D, 8D)));

    loose(0.5F);

    assertThat(shield.bench.player.launched()).isEmpty();
    assertThat(quiver.held(shield.bench.player)).isEqualTo(1);
  }

  @Test
  void aTippedArrowKeepsItsTip() {
    shield.ability(AbilitySlot.THIRD, 1, BorrowedQuiver.class);
    FakeProjectile tipped = shot(shield.zombie(0.5D, 8D));
    tipped.setItem(FakeItem.of("tipped_arrow"));
    blockedShot(tipped);

    loose(1F);

    assertThat(shield.bench.player.launched().get(0).item().type()).isEqualTo(Id.minecraft("tipped_arrow"));
  }

  @Test
  void heldArrowsExpire() throws InterruptedException {
    BorrowedQuiver quiver = shield.ability(AbilitySlot.THIRD, 1, BorrowedQuiver.class);
    quiver.getConfig().expireMillis = 40L;
    blockedShot(shot(shield.zombie(0.5D, 8D)));
    Thread.sleep(80L);

    loose(1F);

    assertThat(quiver.held(shield.bench.player)).isZero();
    assertThat(shield.bench.player.launched()).isEmpty();
  }

  @Test
  void anArrowFromAFarmedShooterIsBlockedButNotHeld() {
    BorrowedQuiver quiver = shield.ability(AbilitySlot.THIRD, 1, BorrowedQuiver.class);
    FakeLiving farmed = shield.zombie(0.5D, 8D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);

    blockedShot(shot(farmed));

    assertThat(quiver.held(shield.bench.player)).isZero();
  }

  @Test
  void aShotWithoutHeldArrowsLoosesOnlyYours() {
    shield.ability(AbilitySlot.THIRD, 1, BorrowedQuiver.class);

    loose(1F);

    assertThat(shield.bench.player.launched()).isEmpty();
  }

  private FakeProjectile loose(float force) {
    FakeProjectile arrow = shield.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y + 1.5D, 1D)));
    arrow.setShooter(shield.bench.player);
    arrow.setVelocity(new Vec3(0D, 0D, 3D));
    arrow.setDamage(2.5D);
    shield.bench.adapt.post(new EntityShootBowEvent(shield.bench.player, FakeItem.tool("bow", 384), FakeItem.of("arrow"), arrow,
        Hand.MAIN_HAND, force, true));
    return arrow;
  }

  private FakeProjectile shot(FakeLiving shooter) {
    FakeProjectile shot = shield.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y + 1D, 1.5D)));
    shot.setShooter(shooter);
    shot.setVelocity(new Vec3(0, 0, -1));
    return shot;
  }

  private EntityDamageByEntityEvent blockedShot(FakeProjectile shot) {
    shield.shield();
    shield.bench.player.setBlocking(true);
    return shield.bench.adapt.post(new EntityDamageByEntityEvent(shield.bench.player, shot, shot.shooter(), DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY, base -> base));
  }
}
