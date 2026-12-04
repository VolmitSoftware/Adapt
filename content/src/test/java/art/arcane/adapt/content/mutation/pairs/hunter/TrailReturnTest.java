package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.StandInBolts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Blocking, third ability: Trail Return bends sent-back shots toward trailed prey. */
class TrailReturnTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "blocking", SkillBlocking.class);
    hunter.bench.player.setBlocking(true);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aSentBackShotFliesAtTheTrailedMob() {
    hunter.learn(AbilitySlot.THIRD, 1);

    FakeProjectile arrow = shotWithPreyAt(6.5D);

    assertThat(arrow.velocity().x()).isGreaterThan(0.5D);
  }

  @Test
  void aShotMirrorGuardParriedAndCancelledStillFliesAtTheTrailedMob() {
    hunter.learn(AbilitySlot.THIRD, 1);

    FakeProjectile arrow = shotWithPreyAt(6.5D, true);

    assertThat(arrow.velocity().x()).isGreaterThan(0.5D);
  }

  @Test
  void theTopLevelSeeksFartherPrey() {
    hunter.learn(AbilitySlot.THIRD, 3);

    FakeProjectile arrow = shotWithPreyAt(14.5D);

    assertThat(arrow.velocity().x()).isGreaterThan(0.5D);
  }

  @Test
  void preyPastTheFirstLevelReachIsNotSought() {
    hunter.learn(AbilitySlot.THIRD, 1);

    FakeProjectile arrow = shotWithPreyAt(14.5D);

    assertThat(arrow.velocity().x()).isLessThanOrEqualTo(0.5D);
  }

  @Test
  void theSentBackShotItselfFliesOnIntoThePrey() {
    hunter.learn(AbilitySlot.THIRD, 1);

    try (StandInBolts bolts = StandInBolts.install()) {
      FakeProjectile arrow = shotWithPreyAt(6.5D);
      Vec3 prey = new Vec3(6.5D, SignatureBench.Y + 1D, 0.5D);
      double closest = arrow.location().position().distance(prey);
      for (int tick = 0; tick < 20 && closest > 1D; tick++) {
        arrow.moveTo(arrow.location().add(arrow.velocity()));
        hunter.bench.advance(1);
        closest = Math.min(closest, arrow.location().position().distance(prey));
      }

      assertThat(bolts.requests()).isZero();
      assertThat(arrow.isValid()).isTrue();
      assertThat(closest).isLessThan(1D);
      assertThat(arrow.yaw()).isNotZero();
    }
  }

  private FakeProjectile shotWithPreyAt(double x) {
    return shotWithPreyAt(x, false);
  }

  private FakeProjectile shotWithPreyAt(double x, boolean parried) {
    hunter.bench.upgrade("blocking", MirrorGuard.class, 1);
    StalkersTrail trail = hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
    HunterMob prey = hunter.zombie(x, 0.5D);
    trail.wounds.mark(hunter.bench.player, prey, 2_000L, 32D, 64);
    HunterMob skeleton = hunter.mob("skeleton", 0.5D, 10.5D);
    FakeProjectile arrow = hunter.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(hunter.bench.world, 0.5D, SignatureBench.Y + 1D, 1.5D)));
    arrow.setShooter(skeleton);
    arrow.setVelocity(new Vec3(0D, 0D, -1.5D));
    hunter.bench.platform.host().track(arrow);
    EntityDamageByEntityEvent hit = new EntityDamageByEntityEvent(hunter.bench.player, arrow, skeleton,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY);
    hit.setCancelled(parried);
    hunter.bench.adapt.post(hit);
    hunter.bench.advance(3);
    return arrow;
  }
}
