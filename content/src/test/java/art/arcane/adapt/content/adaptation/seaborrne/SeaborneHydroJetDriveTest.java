package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakePlayer;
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

/** On a server without client prediction, a Hydro Jet keeps driving the swimmer for its jet ticks. */
class SeaborneHydroJetDriveTest {
  /** Water drag a vanilla client applies to a sprint swimmer each tick. */
  private static final double WATER_DRAG = 0.9D;

  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private SeaborneHydroJet jet;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Swimmer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSeaborne.class));
    AdaptPlayer profile = adapt.join(player);
    Skill<?> seaborne = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("seaborne");
    jet = seaborne.getAdaptations().stream().filter(SeaborneHydroJet.class::isInstance).map(SeaborneHydroJet.class::cast)
        .findFirst().orElseThrow();
    profile.getData().getSkillLine("seaborne").setAdaptation(jet, 1);
    player.setInWater(true);
    player.setSwimming(true);
    player.setFoodLevel(20);
    look(-90F, 0F);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aJetHoldsItsSpeedAgainstWaterDragForEveryJetTick() {
    double speed = press();
    double travelled = speed;
    int ticks = jet.getConfig().jetTicks;

    for (int tick = 1; tick < ticks; tick++) {
      player.setVelocity(player.velocity().multiply(WATER_DRAG));
      platform.scheduler().advance(1);
      assertThat(player.velocity().length()).as("speed on jet tick %d", tick).isCloseTo(speed, within(1.0E-9D));
      assertThat(player.velocity().x()).isGreaterThan(0D);
      travelled += player.velocity().length();
    }

    assertThat(travelled).isCloseTo(speed * ticks, within(1.0E-6D));
    assertThat(travelled).as("blocks a level 1 jet carries").isGreaterThan(7D);
  }

  @Test
  void theDriveEndsAfterItsJetTicks() {
    press();
    platform.scheduler().advance(jet.getConfig().jetTicks);
    player.setVelocity(Vec3.ZERO);

    platform.scheduler().advance(2);

    assertThat(player.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void leavingTheWaterEndsTheDrive() {
    press();
    player.setInWater(false);
    player.setVelocity(Vec3.ZERO);

    platform.scheduler().advance(1);

    assertThat(player.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void theJetBendsTowardANewLookAtItsSteerRate() {
    double speed = press();
    look(0F, 0F);

    platform.scheduler().advance(1);

    Vec3 velocity = player.velocity();
    assertThat(velocity.length()).isCloseTo(speed, within(1.0E-9D));
    assertThat(velocity.z()).isGreaterThan(0.1D);
    assertThat(velocity.x()).isGreaterThan(velocity.z());
  }

  private double press() {
    player.setVelocity(Vec3.ZERO);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    adapt.post(new PlayerToggleSneakEvent(player, false));
    double speed = player.velocity().length();
    assertThat(speed).isGreaterThan(0D);
    return speed;
  }

  private void look(float yaw, float pitch) {
    player.moveTo(player.location().withRotation(yaw, pitch));
  }
}
