package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.RewindShade;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The Rewind mark stands as a glass shade at the marked spot for vanilla viewers, the marker included once away. */
class ChronosRewindMarkTest {
  private static final Id GLASS = Id.minecraft("black_stained_glass");

  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Keeper", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class));
    AdaptPlayer profile = adapt.join(player);
    Adaptation<?> rewind = adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(ChronosRewind.ID);
    profile.getData().getSkillLine("chronos").setAdaptation(rewind, 1);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void markingRaisesAGlassShadeWhereThePlayerStood() {
    press();

    assertThat(shadeParts()).isEqualTo(6);
  }

  @Test
  void theMarkerSeesTheirOwnShadeOnlyOnceTheyHaveSteppedAway() {
    press();
    platform.scheduler().advance(12);
    assertThat(shadeParts()).isEqualTo(6);

    player.moveTo(new Loc(world, 5.5D, 61D, 0.5D));
    platform.scheduler().advance(8);

    assertThat(shadeParts()).isEqualTo(12);
  }

  @Test
  void theMarkersOwnShadeIsGoneWithinFourTicksOfWalkingBackIntoIt() {
    press();
    player.moveTo(new Loc(world, 5.5D, 61D, 0.5D));
    platform.scheduler().advance(8);
    int standing = DisplayRig.live();

    player.moveTo(new Loc(world, 1.6D, 61D, 0.5D));
    platform.scheduler().advance(4);

    assertThat(DisplayRig.live()).isEqualTo(standing - 1);
  }

  @Test
  void theShadeStopsWatchingOnceThePlayerRewinds() {
    press();
    player.moveTo(new Loc(world, 5.5D, 61D, 0.5D));
    press();
    assertThat(player.location().x()).isCloseTo(0.5D, within(1.0E-9D));
    platform.scheduler().advance(4);
    int raised = shadeParts();

    player.moveTo(new Loc(world, 8.5D, 61D, 0.5D));
    platform.scheduler().advance(40);

    assertThat(shadeParts()).isEqualTo(raised);
  }

  @Test
  void afterRewindingTheMarkerSeesThePathShadesThatStandClearOfTheirCamera() {
    press();
    Loc from = player.location();
    for (int x = 1; x <= 6; x++) {
      Loc to = new Loc(world, x + 0.5D, 61D, 0.5D);
      adapt.post(new PlayerMoveEvent(player, from, to));
      player.moveTo(to);
      from = to;
    }
    press();
    assertThat(player.location().x()).isCloseTo(0.5D, within(1.0E-9D));
    platform.scheduler().advance(RewindShade.LIMIT * RewindShade.GAP + 2);

    for (int x = 3; x <= 6; x++) {
      assertThat(glassAt(x + 0.5D)).isEqualTo(6);
    }
    assertThat(glassAt(1.5D)).isZero();
    assertThat(glassAt(2.5D)).isZero();
  }

  @Test
  void pathShadesDeadAheadOfTheMarkerStayOffTheirCrosshair() {
    player.moveTo(new Loc(world, 0.5D, 61D, 0.5D).withRotation(-90F, 0F));
    press();
    Loc from = player.location();
    for (int x = 1; x <= 6; x++) {
      Loc to = new Loc(world, x + 0.5D, 61D, 0.5D).withRotation(-90F, 0F);
      adapt.post(new PlayerMoveEvent(player, from, to));
      player.moveTo(to);
      from = to;
    }
    press();
    assertThat(player.location().x()).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(player.location().yaw()).isEqualTo(-90F);
    platform.scheduler().advance(RewindShade.LIMIT * RewindShade.GAP + 2);

    for (int x = 1; x <= 6; x++) {
      assertThat(glassAt(x + 0.5D)).isZero();
    }
  }

  @Test
  void aShadeIsCentredOnlyWhenPartOfItSitsInTheMiddleThirdOfTheView() {
    Loc eye = new Loc(world, 0D, 62.62D, 0D).withRotation(-90F, 0F);
    List<Transform> body = RewindShade.pose(0D, 0D, 0D);

    assertThat(RewindShadows.centred(eye, new Vec3(5D, 61D, 0D), body)).isTrue();
    assertThat(RewindShadows.centred(eye, new Vec3(5D, 61D, 4D), body)).isFalse();
    assertThat(RewindShadows.centred(eye, new Vec3(-5D, 61D, 0D), body)).isFalse();
  }

  @Test
  void distanceToAShadeIsMeasuredFromItsMiddleLine() {
    Vec3 feet = new Vec3(0D, 61D, 0D);
    assertThat(RewindShadows.away(new Vec3(0D, 62.62D, 0D), feet)).isZero();
    assertThat(RewindShadows.away(new Vec3(3D, 62.62D, 0D), feet)).isCloseTo(3D, within(1.0E-9D));
    assertThat(RewindShadows.away(new Vec3(0D, 64.8D, 0D), feet)).isCloseTo(2D, within(1.0E-9D));
  }

  private int shadeParts() {
    return (int) world.blockDisplays().stream()
        .filter((FakeWorld.DisplayRequest shown) -> shown.block().type().equals(GLASS)
            && shown.location().distance(new Loc(world, 0.5D, 61D, 0.5D)) < 1.0E-9D)
        .count();
  }

  private int glassAt(double x) {
    return (int) world.blockDisplays().stream()
        .filter((FakeWorld.DisplayRequest shown) -> shown.block().type().equals(GLASS)
            && shown.location().distance(new Loc(world, x, 61D, 0.5D)) < 1.0E-9D)
        .count();
  }

  /** The Chronos Trigger as vanilla binds it: sneak and swap hands. */
  private void press() {
    player.setSneaking(true);
    adapt.post(new PlayerSwapHandItemsEvent(player, player.inventory().mainHand(), player.inventory().offHand()));
    player.setSneaking(false);
  }
}
