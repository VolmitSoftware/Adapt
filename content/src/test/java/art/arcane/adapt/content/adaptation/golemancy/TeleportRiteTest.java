package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TeleportRiteTest {
  private final WorldRef world = mock(WorldRef.class);
  private final BlockRef feet = mock(BlockRef.class);
  private final BlockRef head = mock(BlockRef.class);
  private final BlockRef ground = mock(BlockRef.class);
  private final PlayerRef owner = mock(PlayerRef.class);

  TeleportRiteTest() {
    when(world.blockAt(anyInt(), anyInt(), anyInt())).thenReturn(feet);
    when(feet.relative(BlockFace.UP)).thenReturn(head);
    when(feet.relative(BlockFace.DOWN)).thenReturn(ground);
    when(owner.location()).thenReturn(new Loc(world, 0.5D, 64D, 0.5D, 0F, 0F));
  }

  @Test
  void aGolemSentToWhereItsOwnerStandsLandsAheadOfThemAndToTheSide() {
    open(true);
    Loc landing = TeleportRite.landing(new Loc(world, 0.5D, 64D, 0.5D), owner);

    assertThat(landing.z()).isGreaterThan(1.5D);
    assertThat(Math.abs(landing.x() - 0.5D)).isGreaterThan(1D);
    assertThat(landing.distance(new Loc(world, 0.5D, 64D, 0.5D))).isEqualTo(2D, within(1.0E-6D));
  }

  @Test
  void aBlockedLandingKeepsTheDestination() {
    open(false);
    Loc destination = new Loc(world, 0.5D, 64D, 0.5D);

    assertThat(TeleportRite.landing(destination, owner)).isSameAs(destination);
  }

  @Test
  void aDestinationAwayFromTheOwnerIsKept() {
    open(true);
    Loc destination = new Loc(world, 9.5D, 64D, 0.5D);

    assertThat(TeleportRite.landing(destination, owner)).isSameAs(destination);
  }

  private void open(boolean passable) {
    when(feet.isPassable()).thenReturn(passable);
    when(head.isPassable()).thenReturn(passable);
    when(ground.isSolid()).thenReturn(true);
  }
}
