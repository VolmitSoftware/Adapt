package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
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
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Kinetics, first ability: Spring Shield bounces attackers and sends arrows back faster. */
class SpringShieldTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "kinetics", SkillKinetics.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aBlockedMeleeHitPushesTheAttackerAway() {
    shield.ability(AbilitySlot.FIRST, 1, SpringShield.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.blocked(attacker, 3D);
    shield.bench.advance(2);

    assertThat(attacker.velocity().z()).isCloseTo(0.7D, within(0.001D));
  }

  @Test
  void theTopLevelSendsArrowsBackTwiceAsFast() {
    shield.ability(AbilitySlot.FIRST, 3, SpringShield.class);
    FakeProjectile arrow = shot("arrow", shield.zombie(0.5D, 8D));

    assertThat(blockedShot(arrow).isCancelled()).isTrue();
    shield.bench.advance(2);

    assertThat(arrow.velocity().z()).isCloseTo(2D, within(0.001D));
  }

  @Test
  void anUnblockedHitPushesNothing() {
    shield.ability(AbilitySlot.FIRST, 3, SpringShield.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.struck(attacker, 3D);
    shield.bench.advance(2);

    assertThat(attacker.velocity().lengthSquared()).isZero();
  }

  private FakeProjectile shot(String type, FakeLiving shooter) {
    FakeProjectile shot = shield.bench.world.add(new FakeProjectile(Id.minecraft(type),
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
