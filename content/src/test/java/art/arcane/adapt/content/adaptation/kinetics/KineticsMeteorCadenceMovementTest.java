package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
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

class KineticsMeteorCadenceMovementTest {
  private static final String DIVES = "kinetics.meteor.dives";

  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Diver", 0.5D, 80D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillKinetics.class));
    profile = adapt.join(player);
    KineticsMeteorCadence meteor = adapt.core().getAdaptServer().getSkillRegistry().getSkill("kinetics").getAdaptations()
        .stream().filter(KineticsMeteorCadence.class::isInstance).map(KineticsMeteorCadence.class::cast).findFirst()
        .orElseThrow();
    profile.getData().getSkillLine("kinetics").setAdaptation(meteor, 3);
    player.holding(FakeItem.of("mace"));
    player.setOnGround(false);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void sneakingWhileFallingStartsADiveThoughTheServerVelocityStillRises() {
    player.setVelocity(new Vec3(0D, 0.3D, 0D));
    player.setMovement(new Vec3(0D, -0.6D, 0D));

    sneak();

    assertThat(profile.getData().getStat(DIVES)).isPositive();
  }

  @Test
  void sneakingWhileRisingStartsNoDive() {
    player.setVelocity(new Vec3(0D, -0.3D, 0D));
    player.setMovement(new Vec3(0D, 0.3D, 0D));

    sneak();

    assertThat(profile.getData().getStat(DIVES)).isZero();
  }

  private void sneak() {
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
  }
}
