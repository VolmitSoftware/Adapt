package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Nether, third ability: Molten Rebound bounces pearls off lava. */
class MoltenReboundTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillNether.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final int Y = SignatureBench.Y;

  @Test
  void aPearlInLavaBouncesUpOffTheSurface() {
    bench.ability("rift", "nether", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("rift", "nether", AbilitySlot.THIRD, MoltenRebound.class)).isNotNull();
    pool();
    FakeProjectile pearl = pearl();

    ProjectileHitEvent hit = hit(pearl);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(pearl.isValid()).isFalse();
    FakeProjectile bounced = flying();
    assertThat(bounced.shooter()).isSameAs(bench.player);
    assertThat(bounced.location().y()).isGreaterThanOrEqualTo(Y);
    assertThat(bounced.velocity().y()).isGreaterThan(0D);
  }

  @Test
  void spentBouncesDropYouOnTheNearestSolidBlock() {
    bench.ability("rift", "nether", AbilitySlot.THIRD, 1);
    pool();
    hit(pearl());
    FakeProjectile pearl = flying();

    ProjectileHitEvent last = hit(pearl);

    assertThat(last.isCancelled()).isTrue();
    assertThat(pearl.isValid()).isFalse();
    assertThat(bench.world.entities()).noneMatch((EntityRef entity) -> entity instanceof FakeProjectile && entity.isValid());
    BlockRef feet = bench.world.blockAt(bench.player.location());
    assertThat(feet.y()).isEqualTo(Y);
    assertThat(feet.relative(BlockFace.DOWN).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(bench.player.location().distance(new Loc(bench.world, 3.5D, Y, 0.5D))).isLessThan(2D);
  }

  @Test
  void theTopLevelBouncesThreeTimes() {
    bench.ability("rift", "nether", AbilitySlot.THIRD, 3);
    pool();
    FakeProjectile pearl = pearl();

    for (int bounce = 0; bounce < 3; bounce++) {
      assertThat(hit(pearl).isCancelled()).isTrue();
      assertThat(pearl.isValid()).isFalse();
      pearl = flying();
    }
  }

  @Test
  void aPearlOnDryStoneLandsAsUsual() {
    bench.ability("rift", "nether", AbilitySlot.THIRD, 3);
    bench.world.set(3, Y - 1, 0, "stone");
    FakeProjectile pearl = new FakeProjectile(Id.minecraft("ender_pearl"), new Loc(bench.world, 3.5D, Y + 0.1D, 0.5D));
    pearl.setShooter(bench.player);
    bench.world.add(pearl);

    assertThat(bench.adapt.post(new ProjectileHitEvent(pearl, null, bench.world.blockAt(3, Y - 1, 0), BlockFace.UP))
        .isCancelled()).isFalse();
  }

  private void pool() {
    for (int x = -2; x <= 8; x++) {
      for (int z = -2; z <= 2; z++) {
        bench.world.set(x, Y - 1, z, "stone");
      }
    }
    bench.world.set(3, Y - 4, 0, "stone");
    for (int y = Y - 3; y <= Y - 1; y++) {
      bench.world.set(3, y, 0, "lava");
    }
  }

  private FakeProjectile pearl() {
    FakeProjectile pearl = new FakeProjectile(Id.minecraft("ender_pearl"), new Loc(bench.world, 3.5D, Y - 2.5D, 0.5D));
    pearl.setShooter(bench.player);
    pearl.setVelocity(new Vec3(0.3D, -0.8D, 0D));
    return bench.world.add(pearl);
  }

  private ProjectileHitEvent hit(FakeProjectile pearl) {
    pearl.teleport(new Loc(bench.world, 3.5D, Y - 2.5D, 0.5D), TeleportCause.PLUGIN);
    return bench.adapt.post(new ProjectileHitEvent(pearl, null, bench.world.blockAt(3, Y - 4, 0), BlockFace.UP));
  }

  private FakeProjectile flying() {
    return bench.world.entities().stream()
        .filter((EntityRef entity) -> entity instanceof FakeProjectile && entity.isValid())
        .map((EntityRef entity) -> (FakeProjectile) entity)
        .reduce((FakeProjectile first, FakeProjectile second) -> second)
        .orElseThrow();
  }
}
