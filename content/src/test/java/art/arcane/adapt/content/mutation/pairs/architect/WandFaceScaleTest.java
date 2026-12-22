package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class WandFaceScaleTest {
  private static final Id SOURCE = Id.adapt("test/wand_scale");

  @AfterEach
  void stop() {
    WandFace.scale(SOURCE, (PlayerRef player) -> 1D);
  }

  @Test
  void aFactorAboveOneMultipliesTheFaceReach() {
    PlayerRef player = mock(PlayerRef.class);
    WandFace.scale(SOURCE, (PlayerRef who) -> 2D);

    assertThat(WandFace.scaled(player, 3)).isEqualTo(6);
  }

  @Test
  void aFactorAtOrBelowOneLeavesTheReach() {
    PlayerRef player = mock(PlayerRef.class);
    WandFace.scale(SOURCE, (PlayerRef who) -> 0.5D);

    assertThat(WandFace.scaled(player, 3)).isEqualTo(3);
  }
}
