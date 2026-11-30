package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Ranged, third ability: Seen This Shot slows learned shots near you. */
class SeenThisShotTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillRanged.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aShooterThatHitTwiceSendsSlowerArrows() {
    bench.ability("chronos", "ranged", AbilitySlot.THIRD, 1);
    WatchBench.learnDejaVu(bench);
    FakeLiving skeleton = MutationKit.zombie(bench.world, 20.5D, SignatureBench.Y, 0.5D);
    hitBy(skeleton);
    hitBy(skeleton);

    FakeProjectile next = arrow(skeleton, 3.5D);
    bench.adapt.post(new ProjectileLaunchEvent(next));
    bench.handler("chronos", "ranged", AbilitySlot.THIRD, SeenThisShot.class).onTick();
    bench.advance(1);

    assertThat(next.velocity().x()).isCloseTo(-0.9D, within(1.0E-6D));
  }

  @Test
  void aShooterSeenOnceIsNotYetLearned() {
    bench.ability("chronos", "ranged", AbilitySlot.THIRD, 3);
    WatchBench.learnDejaVu(bench);
    FakeLiving skeleton = MutationKit.zombie(bench.world, 20.5D, SignatureBench.Y, 0.5D);
    hitBy(skeleton);

    FakeProjectile next = arrow(skeleton, 3.5D);
    bench.adapt.post(new ProjectileLaunchEvent(next));
    bench.handler("chronos", "ranged", AbilitySlot.THIRD, SeenThisShot.class).onTick();
    bench.advance(1);

    assertThat(next.velocity().x()).isEqualTo(-1D);
  }

  private void hitBy(FakeLiving shooter) {
    FakeProjectile arrow = arrow(shooter, 1.5D);
    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, arrow, shooter, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 2D, false, FinalDamage.IDENTITY));
  }

  private FakeProjectile arrow(FakeLiving shooter, double x) {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(bench.world, x, SignatureBench.Y + 1D, 0.5D)));
    arrow.setShooter(shooter);
    arrow.setVelocity(new Vec3(-1D, 0D, 0D));
    return arrow;
  }
}
