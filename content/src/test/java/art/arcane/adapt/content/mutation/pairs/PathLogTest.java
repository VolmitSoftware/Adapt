package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PathLogTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class, SkillChronos.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void pointsCloserThanTheSpacingAreSkippedAndTheOldestGo() {
    PathLog log = new PathLog(3, 1D);
    log.add(at(0D));
    log.add(at(0.5D));
    log.add(at(1D));
    log.add(at(2D));
    log.add(at(3D));

    assertThat(xs(log.reversed(10))).containsExactly(3D, 2D, 1D);
    assertThat(xs(log.reversed(2))).containsExactly(3D, 2D);
  }

  @Test
  void aGapSplitsTheReversedPath() {
    PathLog log = new PathLog(10, 0D);
    log.add(at(0D));
    log.add(at(1D));
    log.gap();
    assertThat(log.reversed(10)).isEmpty();

    log.add(at(5D));
    log.add(at(6D));

    assertThat(xs(log.reversed(10))).containsExactly(6D, 5D);
  }

  @Test
  void anotherWorldStartsANewStretchAndClearEmpties() {
    FakeWorld other = bench.platform.host().world("other", true);
    PathLog log = new PathLog(10, 0D);
    log.add(at(0D));
    log.add(new Loc(other, 1D, SignatureBench.Y, 0D));

    assertThat(log.reversed(10)).hasSize(1);
    log.clear();
    assertThat(log.reversed(10)).isEmpty();
  }

  @Test
  void aSweepStrikesEachCreatureOnceAlongTheMove() {
    FakeLiving first = SafeTeleportTest.creature(bench, "zombie", 2D);
    FakeLiving second = SafeTeleportTest.creature(bench, "zombie", 4D);
    FakeLiving aside = SafeTeleportTest.creature(bench, "zombie", 4D);
    aside.moveTo(new Loc(bench.world, 4D, SignatureBench.Y, 6D));
    List<LivingRef> struck = new ArrayList<>();

    PathSweep.track(bench.player, 0.5D, 10, 5, (PlayerRef mover, LivingRef target) -> struck.add(target));
    for (double x = 1D; x <= 5D; x += 1D) {
      bench.player.moveTo(at(x));
      bench.advance(1);
    }

    assertThat(struck).containsExactly(first, second);
  }

  @Test
  void aSweepEndsAtItsTargetCapAndOnCancel() {
    SafeTeleportTest.creature(bench, "zombie", 1D);
    SafeTeleportTest.creature(bench, "zombie", 2D);
    FakeLiving later = SafeTeleportTest.creature(bench, "zombie", 6D);
    List<LivingRef> struck = new ArrayList<>();

    PathSweep.track(bench.player, 0.5D, 10, 1, (PlayerRef mover, LivingRef target) -> struck.add(target));
    bench.player.moveTo(at(3D));
    bench.advance(1);
    assertThat(struck).hasSize(1);

    List<LivingRef> second = new ArrayList<>();
    Subscription sweep = PathSweep.track(bench.player, 0.5D, 10, 5,
        (PlayerRef mover, LivingRef target) -> second.add(target));
    sweep.cancel();
    bench.player.moveTo(at(7D));
    bench.advance(1);

    assertThat(second).doesNotContain(later);
  }

  private Loc at(double x) {
    return new Loc(bench.world, x, SignatureBench.Y, 0D);
  }

  private static List<Double> xs(List<Loc> points) {
    List<Double> xs = new ArrayList<>();
    for (Loc point : points) {
      xs.add(point.x());
    }
    return xs;
  }
}
