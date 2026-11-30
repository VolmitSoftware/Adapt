package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Blocking, first ability: Mirrored Masonry sends shots back from your glass. */
class MirroredMasonryTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "blocking", SkillBlocking.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aShotIntoYourGlassFliesBackAtItsShooter() {
    MirroredMasonry mirror = rig.learn(AbilitySlot.FIRST, 1, MirroredMasonry.class);
    mirror.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    BlockRef glass = rig.place(0, SignatureBench.Y, 3, "glass");

    ProjectileHitEvent hit = rig.bench.adapt.post(new ProjectileHitEvent(arrow(), null, glass, BlockFace.SOUTH));

    assertThat(hit.isCancelled()).isTrue();
    assertThat(hit.projectile().velocity().z()).isPositive();
  }

  @Test
  void aShotThatSankIntoTheGlassIsLiftedBackOutBeforeItFlies() {
    MirroredMasonry mirror = rig.learn(AbilitySlot.FIRST, 3, MirroredMasonry.class);
    mirror.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    BlockRef glass = rig.place(0, SignatureBench.Y, 3, "glass");
    FakeProjectile arrow = arrow();
    arrow.teleport(new Loc(rig.bench.world, 0.5D, SignatureBench.Y + 0.5D, 3.95D), TeleportCause.PLUGIN);

    rig.bench.adapt.post(new ProjectileHitEvent(arrow, null, glass, BlockFace.SOUTH));

    assertThat(arrow.location().blockZ()).isEqualTo(4);
    assertThat(arrow.velocity().z()).isPositive();
  }

  @Test
  void ordinaryGlassLetsTheShotLand() {
    MirroredMasonry mirror = rig.learn(AbilitySlot.FIRST, 1, MirroredMasonry.class);
    mirror.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    BlockRef glass = rig.block(0, SignatureBench.Y, 3, "glass");

    ProjectileHitEvent hit = rig.bench.adapt.post(new ProjectileHitEvent(arrow(), null, glass, BlockFace.SOUTH));

    assertThat(hit.isCancelled()).isFalse();
  }

  private FakeProjectile arrow() {
    FakeLiving skeleton = rig.zombie(0.5D, SignatureBench.Y, 9.5D);
    FakeProjectile arrow = rig.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(rig.bench.world, 0.5D, SignatureBench.Y + 0.5D, 4.1D)));
    arrow.setShooter(skeleton);
    arrow.setVelocity(new Vec3(0D, 0D, -1.5D));
    return arrow;
  }
}
