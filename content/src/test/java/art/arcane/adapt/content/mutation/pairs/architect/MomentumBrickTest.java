package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Kinetics, second ability: Momentum Brick adds damage by your speed. */
class MomentumBrickTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "kinetics", SkillKinetics.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aWallBackedTargetTakesTheFullCrushingBonus() {
    rig.learn(AbilitySlot.SECOND, 3, MomentumBrick.class);
    rig.brickbat(5, "stone", 5);
    rig.bench.player.setMovement(new Vec3(0.3D, 0D, 0D));
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);
    rig.block(0, SignatureBench.Y, 4, "stone");
    rig.throwAt(zombie);
    assertThat(zombie.damageTaken()).isGreaterThanOrEqualTo(10D);
  }

  @Test
  void speedAddsDamageUpToTheCap() {
    MomentumBrick brick = rig.learn(AbilitySlot.SECOND, 1, MomentumBrick.class);
    rig.bench.player.setMovement(new Vec3(0.3D, 0D, 0D));

    assertThat(brick.bonus(rig.bench.player, 1)).isEqualTo(3D);
    assertThat(brick.bonus(rig.bench.player, 3)).isEqualTo(5D);
  }

  @Test
  void aStandingThrowGetsNothing() {
    MomentumBrick brick = rig.learn(AbilitySlot.SECOND, 3, MomentumBrick.class);

    assertThat(brick.bonus(rig.bench.player, 3)).isZero();
  }

  @Test
  void aRunningBrickHitsHarder() {
    rig.learn(AbilitySlot.SECOND, 3, MomentumBrick.class);
    rig.brickbat(5, "stone", 5);
    rig.bench.player.setMovement(new Vec3(0.3D, 0D, 0D));
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);

    rig.throwAt(zombie);

    assertThat(zombie.damageTaken()).isGreaterThanOrEqualTo(5D);
  }

  @Test
  void aRunningBrickFlungWithoutThrownBlocksCarriesTheThrowersMotion() {
    rig.learn(AbilitySlot.SECOND, 3, MomentumBrick.class);
    rig.brickbat(5, "stone", 5);
    rig.bench.player.setVelocity(new Vec3(0.3D, 0D, 0D));
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);

    rig.bench.adapt.post(new EntityDamageByEntityEvent(zombie, rig.bench.player, rig.bench.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));

    List<ProjectileRef> balls = rig.balls();
    assertThat(balls).hasSize(1);
    assertThat(balls.get(0).velocity().x()).isGreaterThan(0.25D);
  }
}
