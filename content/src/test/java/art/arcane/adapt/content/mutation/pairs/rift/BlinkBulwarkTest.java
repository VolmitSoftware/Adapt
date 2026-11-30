package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Blocking, first ability: Blink Bulwark blocks every hit for a moment after a blink. */
class BlinkBulwarkTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving attacker;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillBlocking.class));
    attacker = RiftArrivalMoves.zombie(bench, RiftArrivalMoves.FAR_X + 6D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void rightAfterABlinkAMeleeHitIsBlocked() {
    bench.ability("rift", "blocking", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("rift", "blocking", AbilitySlot.FIRST, BlinkBulwark.class)).isNotNull();
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    EntityDamageByEntityEvent hit = hit(attacker);

    assertThat(hit.isCancelled()).isTrue();
  }

  @Test
  void aProjectileGoesBackToItsShooterAtTheLevelsShare() {
    bench.ability("rift", "blocking", AbilitySlot.FIRST, 1);
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));
    FakeProjectile arrow = arrow();

    EntityDamageByEntityEvent hit = hit(arrow);
    bench.advance(2);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(arrow.shooter()).isSameAs(bench.player);
    assertThat(BlockingMirror.reflected(arrow)).isTrue();
    assertThat(arrow.velocity().x()).isGreaterThan(0D);
    EntityDamageByEntityEvent back = bench.adapt.post(new EntityDamageByEntityEvent(attacker, arrow, bench.player,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 6D, false, FinalDamage.IDENTITY));
    assertThat(back.damage()).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void theTopLevelSendsProjectilesBackAtFullDamage() {
    bench.ability("rift", "blocking", AbilitySlot.FIRST, 3);
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));
    FakeProjectile arrow = arrow();

    hit(arrow);
    bench.advance(2);

    EntityDamageByEntityEvent back = bench.adapt.post(new EntityDamageByEntityEvent(attacker, arrow, bench.player,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 6D, false, FinalDamage.IDENTITY));
    assertThat(back.damage()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void aPlainRiftBlinkGuardsToo() {
    bench.ability("rift", "blocking", AbilitySlot.FIRST, 1);
    RiftArrivalMoves.riftBlink(bench, RiftArrivalMoves.far(bench));

    assertThat(hit(attacker).isCancelled()).isTrue();
  }

  @Test
  void withoutABlinkOrAfterAPearlHitsLand() {
    bench.ability("rift", "blocking", AbilitySlot.FIRST, 3);
    assertThat(hit(attacker).isCancelled()).isFalse();

    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    assertThat(hit(attacker).isCancelled()).isFalse();
  }

  private FakeProjectile arrow() {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(bench.world, RiftArrivalMoves.FAR_X + 1D, SignatureBench.Y + 1D, 0.5D)));
    arrow.setShooter(attacker);
    arrow.setVelocity(new Vec3(-1.5D, 0D, 0D));
    return arrow;
  }

  private EntityDamageByEntityEvent hit(EntityRef damager) {
    EntityRef causing = damager instanceof FakeProjectile ? attacker : damager;
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, damager, causing,
        damager instanceof FakeProjectile ? DamageCause.PROJECTILE : DamageCause.ENTITY_ATTACK,
        Id.minecraft(damager instanceof FakeProjectile ? "arrow" : "mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }
}
