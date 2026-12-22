package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeProjectile;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Pickaxe, first ability: Burrowing Pearl bores into stone where a pearl lands. */
class BurrowingPearlTest {
  private static final Id STONE = Id.minecraft("stone");
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillPickaxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aLavaPocketInTheHeadspaceStopsTheBore() {
    bench.ability("rift", "pickaxe", AbilitySlot.FIRST, 3);
    wall("stone");
    bench.world.set(2, Y + 1, 0, "lava");
    assertThat(hitWall(pearl()).isCancelled()).isFalse();
    assertThat(bench.world.blockAt(2, Y, 0).type()).isEqualTo(STONE);
  }

  @Test
  void aClosedLandingLeavesTheWallAndPearlAlone() {
    bench.ability("rift", "pickaxe", AbilitySlot.FIRST, 3);
    wall("stone");
    FakeProjectile pearl = pearl();
    try (ClaimPast ignored = ClaimPast.open(1D, ProtectionCheck.INTERACT)) {
      assertThat(hitWall(pearl).isCancelled()).isFalse();
    }
    assertThat(pearl.isValid()).isTrue();
    assertThat(bench.world.blockAt(2, Y, 0).type()).isEqualTo(STONE);
    assertThat(bench.count(STONE)).isZero();
  }

  @Test
  void aPearlOnAStoneWallBoresARoomAndYouArriveInside() {
    bench.ability("rift", "pickaxe", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("rift", "pickaxe", AbilitySlot.FIRST, BurrowingPearl.class)).isNotNull();
    wall("stone");

    FakeProjectile pearl = pearl();
    ProjectileHitEvent hit = hitWall(pearl);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(pearl.isValid()).isFalse();
    assertThat(bench.world.blockAt(2, Y, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(2, Y + 1, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(3, Y, 0).type()).isEqualTo(STONE);
    assertThat(bench.count(STONE)).isEqualTo(2);
    assertThat(bench.player.location().blockX()).isEqualTo(2);
  }

  @Test
  void theTopLevelBoresAThreeByThreeByThreePlug() {
    bench.ability("rift", "pickaxe", AbilitySlot.FIRST, 3);
    wall("stone");

    hitWall(pearl());

    assertThat(bench.count(STONE)).isEqualTo(27);
    assertThat(bench.world.blockAt(4, Y + 2, 1).isAir()).isTrue();
  }

  @Test
  void aPearlOnDirtLandsAsUsual() {
    bench.ability("rift", "pickaxe", AbilitySlot.FIRST, 3);
    wall("dirt");

    ProjectileHitEvent hit = hitWall(pearl());

    assertThat(hit.isCancelled()).isFalse();
    assertThat(bench.world.blockAt(2, Y, 0).type()).isEqualTo(Id.minecraft("dirt"));
  }

  @Test
  void aPlayerWhoHasNotLearnedItLandsAsUsual() {
    bench.kit.mutate("rift", "pickaxe");
    wall("stone");

    assertThat(hitWall(pearl()).isCancelled()).isFalse();
  }

  private void wall(String type) {
    for (int x = 2; x <= 5; x++) {
      for (int y = Y; y <= Y + 3; y++) {
        for (int z = -2; z <= 2; z++) {
          bench.world.set(x, y, z, type);
        }
      }
    }
  }

  private FakeProjectile pearl() {
    FakeProjectile pearl = new FakeProjectile(Id.minecraft("ender_pearl"), new Loc(bench.world, 1.9D, Y + 0.2D, 0.5D));
    pearl.setShooter(bench.player);
    return bench.world.add(pearl);
  }

  private ProjectileHitEvent hitWall(FakeProjectile pearl) {
    return bench.adapt.post(new ProjectileHitEvent(pearl, null, bench.world.blockAt(2, Y, 0), BlockFace.WEST));
  }
}
