package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.RecordingFx;
import art.arcane.adapt.api.fx.Particles;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Ranged, third ability: Read the Arc widens the parry window against shots. */
class ReadTheArcTest {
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
  void aShotLandingLateInTheWiderWindowStillParries() throws InterruptedException {
    shield.ability(AbilitySlot.THIRD, 3, ReadTheArc.class);
    FakeLiving archer = shield.zombie(0.5D, 10.5D);
    shield.shield();
    shield.bench.player.setBlocking(true);
    shield.raise();
    Thread.sleep(420L);

    shotBy(archer);

    assertThat(readFlash()).isTrue();
  }

  @Test
  void aShotInsideTheUsualWindowParriesAtTheFirstLevel() {
    shield.ability(AbilitySlot.THIRD, 1, ReadTheArc.class);
    FakeLiving archer = shield.zombie(0.5D, 10.5D);
    shield.shield();
    shield.bench.player.setBlocking(true);
    shield.raise();

    shotBy(archer);

    assertThat(readFlash()).isTrue();
  }

  @Test
  void aMeleeHitLateInTheWindowIsNoParry() throws InterruptedException {
    shield.ability(AbilitySlot.THIRD, 3, ReadTheArc.class);
    shield.shield();
    shield.bench.player.setBlocking(true);
    shield.raise();
    Thread.sleep(420L);

    shield.struck(shield.zombie(0.5D, 2.5D), 4D);

    assertThat(readFlash()).isFalse();
  }

  private EntityDamageByEntityEvent shotBy(FakeLiving shooter) {
    FakeProjectile arrow = shield.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y + 1D, 1.5D)));
    arrow.setShooter(shooter);
    arrow.setVelocity(new Vec3(0, 0, -1));
    return shield.bench.adapt.post(new EntityDamageByEntityEvent(shield.bench.player, arrow, shooter, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY, base -> base));
  }

  private boolean readFlash() {
    for (RecordingFx.Particle particle : shield.bench.platform.fx().particles()) {
      if (particle.spec().equals(Particles.END_ROD) && particle.count() == 6) {
        return true;
      }
    }
    return false;
  }
}
