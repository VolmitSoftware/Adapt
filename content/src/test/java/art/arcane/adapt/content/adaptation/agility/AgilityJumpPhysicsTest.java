package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AgilityJumpPhysicsTest {
  @Test
  void airJumpKeepsReportedMovementWhenVerticalMotionIsUnavailable() {
    PlayerRef player = mock(PlayerRef.class);
    when(player.movement()).thenReturn(new Vec3(0.17D, -0.5D, -0.32D));

    AgilityHighJump.airJump(player, 2D);

    double lift = AgilityHighJump.launchVelocity(2D);
    verify(player).sendVerticalMotion(lift);
    verify(player).setVelocity(new Vec3(0.17D, lift, -0.32D));
    verify(player).setFallDistance(0F);
  }

  @Test
  void vanillaStrengthMatchesTheVanillaApex() {
    assertThat(AgilityJumpPhysics.heightForStrength(AgilityJumpPhysics.VANILLA_JUMP_STRENGTH))
        .isCloseTo(1.252203352512D, within(1.0E-12D));
  }

  @Test
  void heightAndStrengthConversionsRoundTrip() {
    double[] heights = {1.5D, 1.75D, 2D, 2.5D};
    for (double height : heights) {
      double strength = AgilityJumpPhysics.strengthForHeight(height);
      assertThat(AgilityJumpPhysics.heightForStrength(strength)).isCloseTo(height, within(1.0E-9D));
    }
  }

  @Test
  void invalidValuesCannotProduceUnsafeAttributeAmounts() {
    assertThat(AgilityJumpPhysics.heightForStrength(Double.NaN)).isZero();
    assertThat(AgilityJumpPhysics.heightForStrength(Double.POSITIVE_INFINITY)).isZero();
    assertThat(AgilityJumpPhysics.strengthForHeight(Double.NaN)).isZero();
    assertThat(AgilityJumpPhysics.strengthForHeight(-1D)).isZero();
    assertThat(AgilityJumpPhysics.bonusForHeight(-1D)).isZero();
  }
}
