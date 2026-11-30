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

  private FakeProjectile shotWithPreyAt(double x) {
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
    hunter.bench.adapt.post(new EntityDamageByEntityEvent(hunter.bench.player, arrow, skeleton, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));
    hunter.bench.advance(3);
    return arrow;
  }
}
