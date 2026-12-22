package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.mutation.pairs.Unaware;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Whether a creature is unaware of a player: unseen, out of sight, or facing away while not after them. */
class UnawareTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillStealth.class));
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 5.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aCreatureFacingAwayIsUnaware() {
    assertThat(Unaware.of(axes.bench.player, zombie)).isTrue();
  }

  @Test
  void aCreatureFacingThePlayerInSightIsAware() {
    faceThePlayer();

    assertThat(Unaware.of(axes.bench.player, zombie)).isFalse();
  }

  @Test
  void aCreatureThatCannotSeeThePlayerIsUnawareEvenFacingThem() {
    faceThePlayer();
    zombie.setLineOfSight(false);

    assertThat(Unaware.of(axes.bench.player, zombie)).isTrue();
  }

  @Test
  void anInvisiblePlayerIsUnseen() {
    faceThePlayer();
    axes.bench.player.setInvisible(true);

    assertThat(Unaware.of(axes.bench.player, zombie)).isTrue();
  }

  private void faceThePlayer() {
    Loc at = zombie.location();
    zombie.moveTo(new Loc(at.world(), at.x(), at.y(), at.z(), 180F, 0F));
  }
}
