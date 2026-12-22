package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class NetherLaneLooksTest {
  @Test
  void striderChargeRunsAlongTheStriderOrTheRidersLook() {
    assertThat(StriderCharge.chargeDirection(new Vec3(0.2D, 0.1D, 0D), new Vec3(0D, 0D, 1D)))
        .isEqualTo(new Vec3(1D, 0D, 0D));
    Vec3 look = StriderCharge.chargeDirection(Vec3.ZERO, new Vec3(0D, -0.6D, 0.8D));
    assertThat(look.y()).isZero();
    assertThat(look.z()).isCloseTo(1D, within(1.0E-9D));
    assertThat(StriderCharge.chargeDirection(null, new Vec3(-1D, 0D, 0D)).x()).isCloseTo(-1D, within(1.0E-9D));
  }

  @Test
  void hellfireBlastIsGroundedOverSolidGroundWithinTwoBlocks() {
    WorldRef world = mock(WorldRef.class);
    BlockRef air = mock(BlockRef.class);
    BlockRef stone = mock(BlockRef.class);
    when(stone.isSolid()).thenReturn(true);
    when(world.blockAt(anyInt(), anyInt(), anyInt())).thenReturn(air);
    when(world.blockAt(anyInt(), eq(62), anyInt())).thenReturn(stone);

    assertThat(HellfireVolley.groundDrop(new Loc(world, 0.5D, 64.5D, 0.5D))).isCloseTo(1.5D, within(1.0E-9D));
    assertThat(HellfireVolley.groundDrop(new Loc(world, 0.5D, 66.5D, 0.5D))).isEqualTo(-1D);
  }
}
