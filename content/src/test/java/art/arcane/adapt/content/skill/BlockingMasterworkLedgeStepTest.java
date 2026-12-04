package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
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

class BlockingMasterworkLedgeStepTest {
  private static final double STEP = 0.45D;

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    for (int x = -1; x <= 1; x++) {
      for (int z = -1; z <= 3; z++) {
        world.set(x, 60, z, "stone");
      }
    }
    world.set(0, 61, 1, "stone");
    adapt = TestAdapt.start(platform, List.of(SkillBlocking.class));
    player = platform.player("Guard", 0.5D, 61D, 0.5D);
    player.inventory().setOffHand(FakeItem.tool("shield", 336));
    player.setOnGround(true);
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  private Loc at(double z) {
    return new Loc(world, 0.5D, 61D, z);
  }

  @Test
  void aWalkTowardAOneBlockLedgeLandsOnTopOfIt() {
    Loc lifted = LedgeStep.destination(at(0.5D), at(0.6D), STEP, 1.8D);

    assertThat(lifted).isNotNull();
    assertThat(lifted.y()).isEqualTo(62D);
    assertThat(lifted.z()).isCloseTo(1.2D, within(1.0E-9D));
  }

  @Test
  void aLedgeTallerThanTheExtraStepStaysAWall() {
    world.set(0, 62, 1, "stone");

    assertThat(LedgeStep.destination(at(0.5D), at(0.6D), STEP, 1.8D)).isNull();
    assertThat(LedgeStep.destination(at(0.5D), at(0.6D), 0D, 1.8D)).isNull();
  }

  @Test
  void aLedgeWithoutHeadroomIsNotClimbed() {
    world.set(0, 63, 1, "stone");

    assertThat(LedgeStep.destination(at(0.5D), at(0.6D), STEP, 1.8D)).isNull();
  }

  @Test
  void standingStillOrWalkingAwayClimbsNothing() {
    assertThat(LedgeStep.destination(at(0.6D), at(0.6D), STEP, 1.8D)).isNull();
    assertThat(LedgeStep.destination(at(0.6D), at(0.5D), STEP, 1.8D)).isNull();
  }

  @Test
  void aMasterworkedShieldBearerWithoutStepHeightIsLiftedOntoTheLedge() {
    player.withoutAttributes(Attributes.STEP_HEIGHT);
    player.setBlocking(true);
    profile.getData().addMasterwork(SkillBlocking.ID);

    PlayerMoveEvent move = adapt.post(new PlayerMoveEvent(player, at(0.5D), at(0.6D)));

    assertThat(move.to().y()).isEqualTo(62D);
  }

  @Test
  void theLiftWaitsForTheShieldTheMasterworkAndAMissingAttribute() {
    player.withoutAttributes(Attributes.STEP_HEIGHT);
    player.setBlocking(true);

    assertThat(adapt.post(new PlayerMoveEvent(player, at(0.5D), at(0.6D))).to().y()).isEqualTo(61D);

    profile.getData().addMasterwork(SkillBlocking.ID);
    player.setBlocking(false);
    assertThat(adapt.post(new PlayerMoveEvent(player, at(0.5D), at(0.6D))).to().y()).isEqualTo(61D);
  }

  @Test
  void aServerWithStepHeightLeavesTheStepToTheAttribute() {
    player.setBlocking(true);
    profile.getData().addMasterwork(SkillBlocking.ID);

    assertThat(adapt.post(new PlayerMoveEvent(player, at(0.5D), at(0.6D))).to().y()).isEqualTo(61D);
  }
}
