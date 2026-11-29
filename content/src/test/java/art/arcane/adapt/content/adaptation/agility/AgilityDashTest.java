package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.content.skill.SkillAgility;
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

class AgilityDashTest {
  private static final Vec3 EAST = new Vec3(1D, 0D, 0D);
  private static final double AIR_KEEP = 0.91D;
  private static final double GROUND_KEEP = 0.6D * 0.91D;

  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AgilityAirDash owner;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Dasher", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillAgility.class));
    adapt.join(player);
    owner = adapt.core().getAdaptServer().getSkillRegistry().getSkill("agility").getAdaptations().stream()
        .filter(AgilityAirDash.class::isInstance).map(AgilityAirDash.class::cast).findFirst().orElseThrow();
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void aGroundedDashCarriesAsFarAsTheSameDashThrownInTheAir() {
    player.setOnGround(true);
    player.setVelocity(new Vec3(0D, -0.0784D, 0D));

    AgilityDash.launch(owner, player, EAST, 0.3D, 0.12D);

    assertThat(groundedCarry(player.velocity())).isCloseTo(0.3D / (1D - AIR_KEEP), within(0.15D));
    assertThat(player.velocity().z()).isZero();
  }

  @Test
  void aGroundedDashLeavesTheGroundWithTheConfiguredLift() {
    player.setOnGround(true);
    player.setVelocity(new Vec3(0D, -0.0784D, 0D));

    AgilityDash.launch(owner, player, EAST, 0.4D, 0.12D);

    assertThat(player.velocity().y()).isEqualTo(0.12D);
    assertThat(groundedCarry(player.velocity())).isCloseTo(0.4D / (1D - AIR_KEEP), within(0.2D));
  }

  @Test
  void anAirborneDashIsAFlatThrowAtTheConfiguredForce() {
    player.setOnGround(false);
    player.setVelocity(new Vec3(0D, -0.5D, 0D));

    AgilityDash.launch(owner, player, EAST, 0.3D, 0.12D);

    assertThat(player.velocity().x()).isEqualTo(0.3D);
    assertThat(player.velocity().y()).isCloseTo(-0.03D, within(1.0E-9D));
  }

  /** Blocks a player launched from flat ground covers with no key held, stepped the way the client moves it. */
  private static double groundedCarry(Vec3 launch) {
    double speed = Math.hypot(launch.x(), launch.z());
    double vertical = launch.y();
    double height = 0D;
    boolean grounded = true;
    double carry = 0D;
    for (int tick = 0; tick < 400; tick++) {
      carry += speed;
      speed *= grounded ? GROUND_KEEP : AIR_KEEP;
      height += vertical;
      grounded = height <= 0D;
      if (grounded) {
        height = 0D;
        vertical = 0D;
      } else {
        vertical = (vertical - 0.08D) * 0.98D;
      }
    }
    return carry;
  }
}
