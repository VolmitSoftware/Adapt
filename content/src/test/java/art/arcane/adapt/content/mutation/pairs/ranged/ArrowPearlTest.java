package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Rift, first ability: Arrow Pearl teleports you to where a pearl-carrying arrow lands. */
class ArrowPearlTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillRift.class));
    archery = new Archery(bench);
    bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("ender_pearl"), 2));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theArcherLandsWhereTheArrowStruckAndThePearlIsSpent() {
    bench.ability("ranged", "rift", AbilitySlot.FIRST, 1);
    BlockPos ground = new BlockPos(0, SignatureBench.Y - 1, 20);
    bench.world.set(ground, FakeBlockState.of("stone"));

    archery.hitBlock(archery.loose(), ground, BlockFace.UP);
    bench.advance(1);

    assertThat(bench.player.location().blockZ()).isEqualTo(20);
    assertThat(bench.player.location().blockY()).isEqualTo(SignatureBench.Y);
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(1);
  }

  @ParameterizedTest
  @EnumSource(value = BlockFace.class, names = {"NORTH", "SOUTH", "WEST", "EAST"})
  void anArrowInAWallLandsTheArcherClearOfIt(BlockFace face) {
    bench.ability("ranged", "rift", AbilitySlot.FIRST, 1);
    BlockPos wall = new BlockPos(-15 * face.dx(), SignatureBench.Y + 1, -15 * face.dz());
    bench.world.set(wall, FakeBlockState.of("stone"));
    bench.world.set(new BlockPos(wall.x(), SignatureBench.Y + 2, wall.z()), FakeBlockState.of("stone"));
    FakeProjectile arrow = archery.loose();
    BlockRef struck = bench.world.blockAt(wall);
    // The game reports the hit with the arrow exactly on the face, which on a north or west face is the wall's own block.
    arrow.moveTo(struck.center().add(face.dx() * 0.5D, 0D, face.dz() * 0.5D));

    bench.adapt.post(new ProjectileHitEvent(arrow, null, struck, face));
    bench.advance(1);

    double fromWall = ((bench.player.location().x() - struck.center().x()) * face.dx())
        + ((bench.player.location().z() - struck.center().z()) * face.dz());
    assertThat(fromWall).as("feet off the wall's centre").isCloseTo(0.9D, within(1.0E-9D));
    assertThat(bench.player.location().blockY()).isEqualTo(SignatureBench.Y + 1);
  }

  @Test
  void aLandingPastTheRangeCapSpendsThePearlWithoutMoving() {
    bench.ability("ranged", "rift", AbilitySlot.FIRST, 1);
    BlockPos ground = new BlockPos(0, SignatureBench.Y - 1, 40);
    bench.world.set(ground, FakeBlockState.of("stone"));

    archery.hitBlock(archery.loose(), ground, BlockFace.UP);
    bench.advance(1);

    assertThat(bench.player.location().blockZ()).isZero();
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(1);
  }

  @Test
  void withoutAPearlInHandNothingRidesTheArrow() {
    bench.ability("ranged", "rift", AbilitySlot.FIRST, 3);
    bench.player.inventory().setOffHand(FakeItem.empty());
    BlockPos ground = new BlockPos(0, SignatureBench.Y - 1, 20);
    bench.world.set(ground, FakeBlockState.of("stone"));

    archery.hitBlock(archery.loose(), ground, BlockFace.UP);
    bench.advance(1);

    assertThat(bench.player.location().blockZ()).isZero();
  }
}
