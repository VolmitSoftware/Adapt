package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Ranged, third ability: Barbed Return sends extra Thorns to a shooter. */
class BarbedReturnTest {
  @TempDir
  Path data;

  private ThornsHitsBench hits;

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillRanged.class, "ranged");
  }

  @AfterEach
  void stop() {
    hits.close();
  }

  @Test
  void aShooterTakesHalfOfThornsExtraAtTheFirstLevel() {
    hits.learn(AbilitySlot.THIRD, 1);
    hits.tide(1);
    hits.struck(hits.zombie(-6.5D), 6D);
    FakeLiving shooter = hits.zombie(20.5D);

    shoot(shooter);

    assertThat(shooter.damageTaken()).isCloseTo(1D + 1.5D, within(1.0E-9D));
  }

  @Test
  void theTopLevelSendsAllOfThornsExtra() {
    hits.learn(AbilitySlot.THIRD, 3);
    hits.tide(1);
    hits.struck(hits.zombie(-6.5D), 6D);
    FakeLiving shooter = hits.zombie(20.5D);

    shoot(shooter);

    assertThat(shooter.damageTaken()).isCloseTo(1D + 3D, within(1.0E-9D));
  }

  @Test
  void theExtraLandsThroughTheHurtCooldownTheReflectionStarted() {
    hits.learn(AbilitySlot.THIRD, 3);
    hits.tide(1);
    hits.struck(hits.zombie(-6.5D), 6D);
    FakeLiving shooter = hits.guardedZombie(20.5D);

    shoot(shooter);

    assertThat(shooter.damageTaken()).isCloseTo(1D + 3D, within(1.0E-9D));
  }

  @Test
  void aMeleeHitGetsNoExtra() {
    hits.learn(AbilitySlot.THIRD, 3);
    hits.tide(1);
    hits.struck(hits.zombie(-6.5D), 6D);
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struck(attacker, 6D);

    assertThat(attacker.damageTaken()).isCloseTo(1D, within(1.0E-9D));
  }

  private void shoot(FakeLiving shooter) {
    FakeProjectile arrow = hits.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(hits.bench.world, 0.5D, SignatureBench.Y + 1.5D, 1.5D)));
    arrow.setShooter(shooter);
    hits.bench.adapt.post(new EntityDamageByEntityEvent(hits.bench.player, arrow, shooter, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 5D, false, FinalDamage.IDENTITY));
    hits.bench.advance(2);
  }
}
