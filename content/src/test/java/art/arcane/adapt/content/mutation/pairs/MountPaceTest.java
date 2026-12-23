package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The rider's game moves the mount: the server sees new places and a velocity of zero. */
class MountPaceTest {
  @TempDir
  Path data;

  private final MountPace pace = new MountPace(new HashMap<>());
  private SignatureBench bench;
  private FakeLiving horse;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTaming.class));
    horse = bench.world.add(new FakeLiving(Id.minecraft("horse"), new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D)));
    horse.addPassenger(bench.player);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theGroundCoveredGivesTheSpeed() {
    gallop(0.4D, 1);

    assertThat(pace.speed(bench.player, horse)).isCloseTo(0.4D, within(1.0E-6D));
    assertThat(pace.velocity(bench.player, horse).x()).isPositive();
  }

  @Test
  void movesThatArriveInPairsReadTheSame() {
    gallop(0.8D, 2);

    assertThat(pace.speed(bench.player, horse)).isCloseTo(0.4D, within(1.0E-6D));
  }

  @Test
  void aMountThatStoppedSendingMovesStandsStill() {
    gallop(0.4D, 1);
    bench.advance(6);

    assertThat(pace.speed(bench.player, horse)).isZero();
  }

  @Test
  void aTeleportIsNoGallop() {
    gallop(0.4D, 1);
    bench.advance(1);
    horse.moveTo(horse.location().add(100D, 0D, 0D));
    pace.sample(bench.player);

    assertThat(pace.speed(bench.player, horse)).isZero();
  }

  @Test
  void aFasterServerVelocityCounts() {
    gallop(0.1D, 1);
    horse.setVelocity(new Vec3(1.5D, 0D, 0D));

    assertThat(pace.speed(bench.player, horse)).isEqualTo(1.5D);
  }

  /** Eight ticks east, {@code step} blocks every {@code every} ticks. */
  private void gallop(double step, int every) {
    pace.sample(bench.player);
    for (int moved = 0; moved < 8; moved += every) {
      bench.advance(every);
      horse.moveTo(horse.location().add(step, 0D, 0D));
      pace.sample(bench.player);
    }
  }
}
