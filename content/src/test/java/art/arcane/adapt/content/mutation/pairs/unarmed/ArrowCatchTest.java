package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Unarmed leading Ranged, second ability: Arrow Catch plucks an arrow from the front out of the air. */
class ArrowCatchTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private GolemMob skeleton;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillRanged.class));
    bench.player.holding(FakeItem.empty());
    skeleton = bench.world.add(new GolemMob(Id.minecraft("skeleton"), new Loc(bench.world, 0.5D, SignatureBench.Y, 12.5D)));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private ArrowCatch learn(int level) {
    bench.ability("unarmed", "ranged", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "ranged", AbilitySlot.SECOND, ArrowCatch.class);
  }

  /** A skeleton's arrow at the player's face moving along {@code dz}: negative comes from the front. */
  private FakeProjectile arrow(double dz) {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(bench.world, 0.5D, SignatureBench.Y + 1.6D, dz < 0D ? 1D : 0D)));
    arrow.setVelocity(new Vec3(0D, 0D, dz));
    arrow.setShooter(skeleton);
    arrow.setPickupRule(ArrowPickup.DISALLOWED);
    return arrow;
  }

  private EntityDamageByEntityEvent hit(FakeProjectile arrow) {
    EntityRef shooter = arrow.shooter();
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, arrow, shooter, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, null));
  }

  @Test
  void anArrowFromTheFrontIsCaughtAndTheHitCancelled() {
    learn(1);
    FakeProjectile arrow = arrow(-1D);

    EntityDamageByEntityEvent e = hit(arrow);

    assertThat(e.isCancelled()).isTrue();
    assertThat(arrow.isValid()).isFalse();
    assertThat(bench.player.inventory().contains(Id.minecraft("arrow"), 1)).isTrue();
  }

  @Test
  void noTimedPunchIsNeeded() {
    learn(1);

    EntityDamageByEntityEvent e = hit(arrow(-1D));

    assertThat(e.isCancelled()).isTrue();
  }

  @Test
  void theCatchThenRestsForItsCooldown() {
    learn(1);
    hit(arrow(-1D));
    FakeProjectile second = arrow(-1D);

    EntityDamageByEntityEvent e = hit(second);

    assertThat(e.isCancelled()).isFalse();
    assertThat(second.isValid()).isTrue();
  }

  @Test
  void anArrowFromBehindLands() {
    learn(3);
    FakeProjectile arrow = arrow(1D);

    EntityDamageByEntityEvent e = hit(arrow);

    assertThat(e.isCancelled()).isFalse();
    assertThat(arrow.isValid()).isTrue();
  }

  @Test
  void aFullMainHandCatchesNothing() {
    learn(3);
    bench.player.holding(FakeItem.of("torch"));

    EntityDamageByEntityEvent e = hit(arrow(-1D));

    assertThat(e.isCancelled()).isFalse();
  }

  @Test
  void anOffHandItemDoesNotStopTheCatch() {
    learn(3);
    bench.player.inventory().setOffHand(FakeItem.of("torch"));

    EntityDamageByEntityEvent e = hit(arrow(-1D));

    assertThat(e.isCancelled()).isTrue();
  }

  @Test
  void anUnpaidOrCopiedShotCannotBeCaughtForAmmo() {
    learn(3);
    FakeProjectile free = arrow(-1D);
    free.setShooter(bench.player);
    free.setPickupRule(ArrowPickup.CREATIVE_ONLY);
    FakeProjectile copy = arrow(-1D);
    RangedProjectiles.markCopy(copy);

    hit(free);
    hit(copy);

    assertThat(free.isValid()).isTrue();
    assertThat(copy.isValid()).isTrue();
    assertThat(bench.count(Id.minecraft("arrow"))).isZero();
  }

  @Test
  void aFarmedSkeletonsArrowIsStoppedButGivesNoAmmo() {
    learn(1);
    bench.adapt.post(new CreatureSpawnEvent(skeleton, skeleton.location(), CreatureSpawnEvent.Reason.SPAWNER));
    FakeProjectile arrow = arrow(-1D);

    EntityDamageByEntityEvent e = hit(arrow);

    assertThat(e.isCancelled()).isTrue();
    assertThat(arrow.isValid()).isFalse();
    assertThat(bench.count(Id.minecraft("arrow"))).isZero();
  }
}
