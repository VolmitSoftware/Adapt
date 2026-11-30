package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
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

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Nether, first ability: Ember Guard turns fire shots back and burns blocked attackers. */
class EmberGuardTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "nether", SkillNether.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aBlockedFireballFliesBackAtTheTopLevel() {
    shield.ability(AbilitySlot.FIRST, 3, EmberGuard.class);
    FakeLiving blaze = shield.zombie(0.5D, 6D);
    FakeProjectile shot = shot("small_fireball", blaze);

    EntityDamageByEntityEvent hit = shotAt(shot, blaze);
    shield.bench.advance(2);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(shot.shooter()).isSameAs(shield.bench.player);
  }

  @Test
  void whileBurningABlockedMeleeHitSetsTheAttackerAlight() {
    shield.ability(AbilitySlot.FIRST, 1, EmberGuard.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.bench.player.setFireTicks(60);

    shield.blocked(attacker, 4D);

    assertThat(attacker.fireTicks()).isEqualTo(40);
  }

  @Test
  void arrowsStayAndACoolPlayerBurnsNothing() {
    shield.ability(AbilitySlot.FIRST, 3, EmberGuard.class);
    FakeLiving skeleton = shield.zombie(0.5D, 6D);
    FakeProjectile arrow = shot("arrow", skeleton);
    assertThat(shotAt(arrow, skeleton).isCancelled()).isFalse();

    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.blocked(attacker, 4D);
    assertThat(attacker.fireTicks()).isZero();
  }

  private FakeProjectile shot(String type, FakeLiving shooter) {
    FakeProjectile shot = new FakeProjectile(Id.minecraft(type), new Loc(shield.bench.world, 0.5D, SignatureBench.Y + 1D, 1.5D));
    shot.setShooter(shooter);
    shot.setVelocity(new Vec3(0, 0, -1));
    return shield.bench.world.add(shot);
  }

  private EntityDamageByEntityEvent shotAt(FakeProjectile shot, FakeLiving shooter) {
    shield.shield();
    shield.bench.player.setBlocking(true);
    return shield.bench.adapt.post(new EntityDamageByEntityEvent(shield.bench.player, shot, shooter, DamageCause.PROJECTILE,
        Id.minecraft("fireball"), 5D, false, FinalDamage.IDENTITY, base -> base));
  }
}
