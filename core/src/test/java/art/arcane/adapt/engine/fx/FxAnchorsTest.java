package art.arcane.adapt.engine.fx;

import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The hand side sits below and beside the eye on the body's heading; a contact sits on the body facing the actor. */
class FxAnchorsTest {
  private static final WorldRef WORLD = mock(WorldRef.class);
  // Half the vertical angle of the centre third of a 70 degree view.
  private static final double CENTRE_THIRD = 70D / 6D;

  @ParameterizedTest
  @ValueSource(floats = {0F, 90F, -135F, 180F})
  void theMainHandSitsAHandAboveTheFeetBesideAndAheadOfTheBody(float yaw) {
    PlayerRef player = player(yaw, 0F);
    Vec3 forward = Vec3.fromRotation(yaw, 0F);
    Vec3 right = forward.cross(Vec3.UP);

    Vec3 offset = FxAnchors.handOffset(player, Hand.MAIN_HAND);
    Loc hand = FxAnchors.hand(player, Hand.MAIN_HAND);

    assertThat(offset.y()).isCloseTo(1.0D, within(1E-9D));
    assertThat(offset.dot(forward)).isCloseTo(0.5D, within(1E-9D));
    assertThat(offset.dot(right)).isCloseTo(0.35D, within(1E-9D));
    assertThat(hand.position().distance(new Vec3(4, 64, 3).add(offset))).isLessThan(1E-9D);
    assertThat(hand.world()).isSameAs(WORLD);
  }

  @Test
  void theOffHandMirrorsTheMainHandAcrossTheBody() {
    PlayerRef player = player(30F, 0F);
    Vec3 main = FxAnchors.handOffset(player, Hand.MAIN_HAND);
    Vec3 off = FxAnchors.handOffset(player, Hand.OFF_HAND);
    Vec3 side = FxAnchors.side(player, Hand.MAIN_HAND);

    assertThat(side.length()).isCloseTo(1D, within(1E-9D));
    assertThat(side.y()).isZero();
    assertThat(FxAnchors.side(player, Hand.OFF_HAND).add(side).length()).isLessThan(1E-9D);
    assertThat(main.subtract(off).dot(side)).isCloseTo(0.7D, within(1E-9D));
    assertThat(main.y()).isEqualTo(off.y());
  }

  @Test
  void aLeftHandedPlayersMainHandSitsOnTheLeft() {
    PlayerRef player = player(30F, 0F);
    when(player.leftHanded()).thenReturn(true);
    Vec3 right = Vec3.fromRotation(30F, 0F).cross(Vec3.UP);

    assertThat(FxAnchors.handOffset(player, Hand.MAIN_HAND).dot(right)).isCloseTo(-0.35D, within(1E-9D));
    assertThat(FxAnchors.handOffset(player, Hand.OFF_HAND).dot(right)).isCloseTo(0.35D, within(1E-9D));
  }

  @ParameterizedTest
  @ValueSource(floats = {-90F, 0F, 45F, 90F})
  void theHandIgnoresPitchAndStaysOutOfTheCentreOfTheView(float pitch) {
    PlayerRef player = player(0F, pitch);
    Loc eye = player.eyeLocation();

    Vec3 toHand = FxAnchors.hand(player, Hand.MAIN_HAND).position().subtract(eye.position());

    assertThat(FxAnchors.handOffset(player, Hand.MAIN_HAND)).isEqualTo(FxAnchors.handOffset(player(0F, 0F), Hand.MAIN_HAND));
    assertThat(Math.toDegrees(Math.acos(toHand.normalize().dot(eye.direction())))).isGreaterThan(CENTRE_THIRD);
  }

  @Test
  void aShieldSitsAtTheOffHandSideAheadOfTheBodyAndFollowsTheMainArm() {
    PlayerRef player = player(30F, 0F);
    Vec3 forward = Vec3.fromRotation(30F, 0F);
    Vec3 right = forward.cross(Vec3.UP);

    Vec3 shield = FxAnchors.shield(player, Hand.OFF_HAND).position().subtract(new Vec3(4, 64, 3));
    assertThat(shield.y()).isCloseTo(1.15D, within(1E-9D));
    assertThat(shield.dot(forward)).isCloseTo(0.45D, within(1E-9D));
    assertThat(shield.dot(right)).isCloseTo(-0.25D, within(1E-9D));

    when(player.leftHanded()).thenReturn(true);
    assertThat(FxAnchors.shield(player, Hand.OFF_HAND).position().subtract(new Vec3(4, 64, 3)).dot(right))
        .isCloseTo(0.25D, within(1E-9D));
  }

  @Test
  void aContactSitsAtHitHeightOnTheSideOfTheBodyFacingTheActor() {
    LivingRef target = target(10, 64, 3, 1.8D, 0.6D);

    Loc contact = FxAnchors.contact(target, new Loc(WORLD, 4, 64, 3));

    assertThat(contact.x()).isCloseTo(9.7D, within(1E-9D));
    assertThat(contact.y()).isCloseTo(64D + 1.8D * 0.6D, within(1E-9D));
    assertThat(contact.z()).isCloseTo(3D, within(1E-9D));
  }

  @Test
  void anActorStraightAboveTouchesTheMiddleOfTheBody() {
    LivingRef target = target(10, 64, 3, 0.9D, 1.4D);

    Loc contact = FxAnchors.contact(target, new Loc(WORLD, 10, 70, 3));

    assertThat(contact.position().distance(new Vec3(10, 64 + 0.9D * 0.6D, 3))).isLessThan(1E-9D);
  }

  @Test
  void anActorInsideTheBodyStopsTheContactAtTheActor() {
    LivingRef target = target(10, 64, 3, 2D, 2D);

    Loc contact = FxAnchors.contact(target, new Loc(WORLD, 10.4D, 64, 3));

    assertThat(contact.x()).isCloseTo(10.4D, within(1E-9D));
  }

  private static PlayerRef player(float yaw, float pitch) {
    PlayerRef player = mock(PlayerRef.class);
    when(player.location()).thenReturn(new Loc(WORLD, 4, 64, 3, yaw, pitch));
    when(player.eyeLocation()).thenReturn(new Loc(WORLD, 4, 65.62D, 3, yaw, pitch));
    return player;
  }

  private static LivingRef target(double x, double y, double z, double height, double width) {
    LivingRef target = mock(LivingRef.class);
    when(target.location()).thenReturn(new Loc(WORLD, x, y, z, 77F, 0F));
    when(target.height()).thenReturn(height);
    when(target.width()).thenReturn(width);
    return target;
  }
}
