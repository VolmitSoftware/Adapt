package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Seaborne, second ability: how high Water Skim carries the sprinter. */
class WaterSkimTest {
  private static final double SURFACE = SignatureBench.Y - 1D / 9D;

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "seaborne", SkillSeaborne.class);
    k.learn(AbilitySlot.SECOND, 3, WaterSkim.class);
    k.bench.world.set(0, SignatureBench.Y - 1, 0, "water");
    k.bench.player.setSprinting(true);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aSkimSettlesJustOverTheWaterInsteadOfClimbing() {
    double highest = skim(120, 0);

    assertThat(k.bench.player.location().y()).isCloseTo(SURFACE + 0.05D, within(0.01D));
    assertThat(highest).isLessThanOrEqualTo(SignatureBench.Y);
  }

  @Test
  void aSkimSettlesTheSameForAPlayerWhoseMovesArriveLate() {
    double highest = skim(120, 3);

    assertThat(k.bench.player.location().y()).isCloseTo(SURFACE + 0.05D, within(0.02D));
    assertThat(highest).isLessThanOrEqualTo(SignatureBench.Y);
  }

  @Test
  void aSkimOverShallowFlowingWaterSettlesOnItsLowerSurface() {
    k.bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of("water").with("level", "4"));

    skim(120, 0);

    assertThat(k.bench.player.location().y()).isCloseTo(SignatureBench.Y - 1D + 4D / 9D + 0.05D, within(0.01D));
  }

  @Test
  void aLeapOfThePlayersOwnIsLeftAlone() {
    move(k.bench.player.location());
    k.bench.player.setMovement(new Vec3(0D, 0.42D, 0D));

    move(k.bench.player.location());

    assertThat(k.bench.player.velocity().y()).isEqualTo(0.42D);
  }

  /** Runs {@code steps} moves, each carrying the player by the speed sent {@code late} moves before; the highest feet. */
  private double skim(int steps, int late) {
    Deque<Vec3> sent = new ArrayDeque<>();
    double highest = k.bench.player.location().y();
    for (int step = 0; step < steps; step++) {
      move(k.bench.player.location());
      sent.addLast(k.bench.player.velocity());
      Vec3 carried = sent.size() > late ? sent.removeFirst() : Vec3.ZERO;
      k.bench.player.setMovement(carried);
      k.bench.player.moveTo(k.bench.player.location().add(carried));
      highest = Math.max(highest, k.bench.player.location().y());
    }
    return highest;
  }

  private void move(Loc feet) {
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, feet, feet));
  }
}
