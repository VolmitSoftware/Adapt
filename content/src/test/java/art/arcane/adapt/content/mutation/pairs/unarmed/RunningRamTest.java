package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Unarmed leading Kinetics, second ability: Running Ram scales the charge with speed. */
class RunningRamTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillKinetics.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private RunningRam learn(int level) {
    bench.ability("unarmed", "kinetics", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "kinetics", AbilitySlot.SECOND, RunningRam.class);
  }

  private void run(double blocksPerTick) {
    bench.player.setSprinting(true);
    bench.adapt.post(new PlayerMoveEvent(bench.player, new Loc(bench.world, 0.5D, SignatureBench.Y, 0D),
        new Loc(bench.world, 0.5D, SignatureBench.Y, blocksPerTick)));
  }

  @Test
  void aChargeAtFullSpeedAddsThreeAtTheFirstLevel() {
    learn(1);
    double walking = bench.kit.hit(bench.player, zombie, 5D, false).damage();
    run(0.6D);

    assertThat(bench.kit.hit(bench.player, zombie, 5D, false).damage() - walking).isCloseTo(3D, within(0.25D));
  }

  @Test
  void theTopLevelAddsFourAtFullSpeed() {
    learn(3);
    double walking = bench.kit.hit(bench.player, zombie, 5D, false).damage();
    run(0.6D);

    assertThat(bench.kit.hit(bench.player, zombie, 5D, false).damage() - walking).isGreaterThanOrEqualTo(4D);
  }

  @Test
  void aSlowChargeAddsNothing() {
    RunningRam ram = learn(3);
    run(0.1D);

    assertThat(ram.speedShare(bench.player)).isZero();
  }
}
