package art.arcane.adapt.api.world;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** A plain-tier flight to a player lands beside that player's main hand, and a private flight reaches only its viewer. */
class FlyInRigLandingTest {
  private static final WorldRef WORLD = mock(WorldRef.class);

  @Test
  void aFlightToALeftHandedPlayerLandsOnTheLeft() {
    Vec3 right = Vec3.fromRotation(0F, 0F).cross(Vec3.UP);

    Vec3 rightHand = FlyInRig.landing(player(false), FlyInSpec.FlightEnd.HAND).subtract(new Vec3(4, 64, 3));
    Vec3 leftHand = FlyInRig.landing(player(true), FlyInSpec.FlightEnd.HAND).subtract(new Vec3(4, 64, 3));

    assertThat(rightHand.dot(right)).isCloseTo(FlyInPath.HAND_SIDE, within(1E-9D));
    assertThat(leftHand.dot(right)).isCloseTo(-FlyInPath.HAND_SIDE, within(1E-9D));
  }

  @Test
  void aPrivateFlightReachesOnlyItsViewerWithinTheCallersAudience() {
    PlayerRef owner = player(false);
    PlayerRef bystander = player(false);
    when(owner.uuid()).thenReturn(new UUID(0L, 1L));
    when(bystander.uuid()).thenReturn(new UUID(0L, 2L));
    FlyInSpec spec = FlyInSpec.SINGLE.onlyFor(owner);

    assertThat(FlyInRig.audience(spec, (PlayerRef viewer) -> true).test(owner)).isTrue();
    assertThat(FlyInRig.audience(spec, (PlayerRef viewer) -> true).test(bystander)).isFalse();
    assertThat(FlyInRig.audience(spec, (PlayerRef viewer) -> false).test(owner)).isFalse();
    assertThat(FlyInRig.audience(FlyInSpec.SINGLE, (PlayerRef viewer) -> true).test(bystander)).isTrue();
  }

  private static PlayerRef player(boolean leftHanded) {
    PlayerRef player = mock(PlayerRef.class);
    when(player.location()).thenReturn(new Loc(WORLD, 4, 64, 3, 0F, 0F));
    when(player.eyeLocation()).thenReturn(new Loc(WORLD, 4, 65.62D, 3, 0F, 0F));
    when(player.width()).thenReturn(0.6D);
    when(player.leftHanded()).thenReturn(leftHanded);
    return player;
  }
}
