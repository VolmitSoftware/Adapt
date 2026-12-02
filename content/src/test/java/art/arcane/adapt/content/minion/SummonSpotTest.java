package art.arcane.adapt.content.minion;

import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class SummonSpotTest {
  private final WorldRef world = mock(WorldRef.class);

  @Test
  void aSummonOnItsOwnerCrowdsThemAndOneAStepAwayDoesNot() {
    Loc owner = new Loc(world, 0.5D, 64.0D, 0.5D);

    assertThat(SummonSpot.crowds(owner, owner)).isTrue();
    assertThat(SummonSpot.crowds(owner, owner.add(2.0D, 0.0D, 0.0D))).isFalse();
    assertThat(SummonSpot.crowds(owner, owner.add(0.0D, 5.0D, 0.0D))).isFalse();
  }

  @Test
  void theFirstSpotIsBehindTheOwnerAndNoSpotIsInsideThem() {
    List<Vec3> facingSouth = SummonSpot.offsets(0.0F);

    assertThat(facingSouth.get(0).z()).isCloseTo(-SummonSpot.REACH, org.assertj.core.data.Offset.offset(1.0E-9D));
    Loc owner = new Loc(world, 0.0D, 64.0D, 0.0D);
    for (Vec3 offset : SummonSpot.offsets(213.0F)) {
      assertThat(SummonSpot.crowds(owner, owner.add(offset))).isFalse();
    }
  }

  @Test
  void aFlankSpotStartsAtTheOwnersSideOffTheCameraLine() {
    List<Vec3> facingSouth = SummonSpot.flankOffsets(0.0F);

    assertThat(facingSouth.get(0).z()).isCloseTo(0.0D, org.assertj.core.data.Offset.offset(1.0E-9D));
    assertThat(Math.abs(facingSouth.get(0).x())).isCloseTo(SummonSpot.REACH, org.assertj.core.data.Offset.offset(1.0E-9D));
    Loc owner = new Loc(world, 0.0D, 64.0D, 0.0D);
    for (Vec3 offset : SummonSpot.flankOffsets(97.0F)) {
      assertThat(SummonSpot.crowds(owner, owner.add(offset))).isFalse();
    }
  }
}
