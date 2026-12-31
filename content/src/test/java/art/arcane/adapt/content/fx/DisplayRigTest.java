package art.arcane.adapt.content.fx;

import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeDisplay;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A part stands where it was first shown until every client has drawn it once: a move sent sooner starts on the second
 * tick and still arrives on time.
 */
class DisplayRigTest {
  private static final Transform LOW = at(0D);
  private static final Transform HIGH = at(4D);
  private static final Transform HIGHER = at(9D);

  @TempDir
  Path data;

  private SignatureBench bench;
  private DisplayRig rig;
  private BlockDisplayRef part;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillKinetics.class));
    bench.world.spawnDisplays();
    rig = DisplayRig.open(bench.registry.getSkill("kinetics"), new Loc(bench.world, 2D, SignatureBench.Y, 0D), 48D, 40,
        FxKind.AESTHETIC, bench.player, (PlayerRef viewer) -> true);
    part = rig.block(Id.minecraft("stone"), LOW, null);
  }

  @AfterEach
  void stop() {
    DisplayRig.closeAll();
    bench.close();
  }

  @Test
  void aMoveOnTheFirstTickStartsOnTheSecondAndArrivesOnTime() {
    rig.reveal();
    rig.later(1, () -> rig.pose(part, HIGH, 6));

    bench.advance(1);
    assertThat(part.transform()).isEqualTo(LOW);

    bench.advance(1);
    assertThat(part.transform()).isEqualTo(HIGH);
    assertThat(shown().interpolationDuration()).isEqualTo(5);
  }

  @Test
  void aNewerMoveReplacesTheOneThatWaits() {
    rig.reveal();
    rig.later(1, () -> rig.pose(part, HIGH, 6));
    rig.later(2, () -> rig.pose(part, HIGHER, 3));

    bench.advance(4);

    assertThat(part.transform()).isEqualTo(HIGHER);
    assertThat(shown().interpolationDuration()).isEqualTo(3);
  }

  @Test
  void aMoveTooShortToWaitAndAMoveBeforeTheShowingGoAtOnce() {
    rig.pose(part, HIGH, 6);
    assertThat(part.transform()).isEqualTo(HIGH);

    rig.reveal();
    rig.later(1, () -> rig.pose(part, LOW, 1));
    bench.advance(1);

    assertThat(part.transform()).isEqualTo(LOW);
  }

  @Test
  void aPartAddedToAShownRigStandsFirstToo() {
    rig.reveal();
    bench.advance(5);
    BlockDisplayRef added = rig.block(Id.minecraft("stone"), LOW, null);
    rig.later(1, () -> rig.pose(added, HIGH, 6));

    bench.advance(1);
    assertThat(added.transform()).isEqualTo(LOW);

    bench.advance(1);
    assertThat(added.transform()).isEqualTo(HIGH);
  }

  @Test
  void laterMovesDoNotWait() {
    rig.reveal();
    rig.later(5, () -> rig.pose(part, HIGH, 6));

    bench.advance(5);

    assertThat(part.transform()).isEqualTo(HIGH);
    assertThat(shown().interpolationDuration()).isEqualTo(6);
  }

  @Test
  void aPoseThePartHasOrReachesInTimeIsNotSentAgain() {
    rig.reveal();
    bench.advance(5);
    rig.pose(part, HIGH, 6);
    bench.advance(2);
    rig.pose(part, HIGH, 5);
    assertThat(shown().interpolationDuration()).isEqualTo(6);

    bench.advance(10);
    rig.pose(part, HIGH, 3);
    assertThat(shown().interpolationDuration()).isEqualTo(6);
  }

  @Test
  void theSamePoseSoonerIsSent() {
    rig.reveal();
    bench.advance(5);
    rig.pose(part, HIGH, 10);
    rig.pose(part, HIGH, 2);

    assertThat(shown().interpolationDuration()).isEqualTo(2);
  }

  private FakeDisplay shown() {
    return bench.world.displays().getFirst();
  }

  private static Transform at(double height) {
    return new Transform(new Vec3(0D, height, 0D), Quat.IDENTITY, new Vec3(1D, 1D, 1D), Quat.IDENTITY);
  }
}
