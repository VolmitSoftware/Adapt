package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The placement and sound rules behind Heartseeker's plain trail and Ricochet Bolt's bounce. */
class RangedRealismRulesTest {
  @Test
  void thePlainHeartseekerTrailNeverStartsWithinTwoBlocksOfTheEye() {
    Vec3 eye = new Vec3(0D, 65.6D, 0D);
    List<Vec3> points = RangedHeartseeker.trailPoints(new Vec3(0D, 65.6D, 0D), new Vec3(0D, 65.6D, 6D), eye, 0.35D, 64);
    assertThat(points).isNotEmpty();
    for (Vec3 point : points) {
      assertThat(point.distanceSquared(eye)).isGreaterThanOrEqualTo(RangedHeartseeker.TRAIL_EYE_CLEARANCE * RangedHeartseeker.TRAIL_EYE_CLEARANCE);
    }
  }

  @Test
  void thePlainHeartseekerTrailKeepsToTheLastTwelveBlocksAndItsPointLimit() {
    Vec3 far = new Vec3(500D, 64D, 0D);
    List<Vec3> points = RangedHeartseeker.trailPoints(new Vec3(0D, 64D, 0D), new Vec3(40D, 64D, 0D), far, 0.35D, 400);
    assertThat(points.getFirst().x()).isCloseTo(28D, within(1.0E-9D));
    assertThat(RangedHeartseeker.trailPoints(new Vec3(0D, 64D, 0D), new Vec3(40D, 64D, 0D), far, 0.35D, 5)).hasSize(5);
  }

  @Test
  void aBounceSoundsLikeTheBlockItStruck() {
    assertThat(RicochetSounds.hit(Id.minecraft("oak_planks"))).isEqualTo(Id.minecraft("block.wood.hit"));
    assertThat(RicochetSounds.hit(Id.minecraft("sandstone"))).isEqualTo(RicochetSounds.STONE);
    assertThat(RicochetSounds.hit(Id.minecraft("sand"))).isEqualTo(Id.minecraft("block.sand.hit"));
    assertThat(RicochetSounds.hit(Id.minecraft("oak_leaves"))).isEqualTo(Id.minecraft("block.grass.hit"));
    assertThat(RicochetSounds.hit(Id.minecraft("iron_ore"))).isEqualTo(RicochetSounds.STONE);
    assertThat(RicochetSounds.hit(Id.minecraft("iron_block"))).isEqualTo(Id.minecraft("block.metal.hit"));
    assertThat(RicochetSounds.hit(Id.minecraft("glass"))).isEqualTo(Id.minecraft("block.glass.hit"));
    assertThat(RicochetSounds.hit(Id.minecraft("polished_deepslate"))).isEqualTo(Id.minecraft("block.deepslate.hit"));
    assertThat(RicochetSounds.hit(Id.minecraft("obsidian"))).isEqualTo(RicochetSounds.STONE);
    assertThat(RicochetSounds.hit(Id.minecraft("sea_lantern"))).isEqualTo(Id.minecraft("block.glass.hit"));
    assertThat(RicochetSounds.hit(Id.minecraft("deepslate_iron_ore"))).isEqualTo(Id.minecraft("block.deepslate.hit"));
  }

  @Test
  void eachBounceRingsALittleHigherUpToACap() {
    assertThat(RangedRicochetBolt.bouncePitch(1)).isCloseTo(1.3F, within(1.0E-5F));
    assertThat(RangedRicochetBolt.bouncePitch(3)).isGreaterThan(RangedRicochetBolt.bouncePitch(2));
    assertThat(RangedRicochetBolt.bouncePitch(20)).isEqualTo(2.0F);
  }

  @Test
  void theBounceIsDrawnOnTheStruckFaceNotInsideTheBlock() {
    WorldRef world = mock(WorldRef.class);
    BlockRef block = mock(BlockRef.class);
    when(block.center()).thenReturn(new Loc(world, 10.5D, 64.5D, 3.5D));
    Loc impact = RangedRicochetBolt.impactPoint(new Loc(world, 9.7D, 64.8D, 3.2D), block, new Vec3(-1D, 0D, 0D));
    assertThat(impact.x()).isCloseTo(10D - 0.02D, within(1.0E-9D));
    assertThat(impact.y()).isCloseTo(64.8D, within(1.0E-9D));
    assertThat(impact.z()).isCloseTo(3.2D, within(1.0E-9D));
  }
}
