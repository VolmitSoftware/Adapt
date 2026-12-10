package art.arcane.adapt.content.skill.kinetics;

import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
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

/** Kinetics pays for the player's own bounces; Bukkit sends no move event for a rider, so no platform pays a ride. */
class KineticsRiderTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Rider", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillKinetics.class));
    profile = adapt.join(player);
    platform.world().set(0, 60, 0, "slime_block");
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aBounceOnFootPays() {
    double before = xp();

    bounce();

    assertThat(xp()).isGreaterThan(before);
  }

  @Test
  void aBounceRiddenOnAMountPaysNothing() {
    FakeLiving horse = platform.world().add(new FakeLiving(Id.minecraft("horse"), player.location()));
    horse.addPassenger(player);
    double before = xp();

    bounce();

    assertThat(xp()).isEqualTo(before);
  }

  private void bounce() {
    Loc top = player.location().add(0D, 1D, 0D);
    Loc low = player.location();
    adapt.post(new PlayerMoveEvent(player, top, low));
    adapt.post(new PlayerMoveEvent(player, low, low.add(0D, 0.5D, 0D)));
    platform.scheduler().advance(2);
  }

  private double xp() {
    PlayerSkillLine line = profile.getData().getSkillLine("kinetics");
    line.flushXpPool(null);
    return line.getXp();
  }
}
