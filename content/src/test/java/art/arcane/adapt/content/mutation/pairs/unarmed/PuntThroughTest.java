package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillUnarmed;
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

/** Unarmed leading Rift, first ability: Punt Through knocks a mob through a rift. */
class PuntThroughTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillRift.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private PuntThrough learn(int level) {
    bench.ability("unarmed", "rift", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "rift", AbilitySlot.FIRST, PuntThrough.class);
  }

  @Test
  void aSuckerPunchSendsTheMobFourBlocksAlongYourLookAtTheFirstLevel() {
    learn(1);
    bench.player.setSprinting(true);

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(zombie.location().z()).isCloseTo(6.5D, within(1.0E-6D));
    assertThat(zombie.location().y()).isCloseTo(SignatureBench.Y + 3D, within(1.0E-6D));
  }

  @Test
  void theTopLevelSendsItEightBlocks() {
    learn(3);
    bench.player.setSprinting(true);

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(zombie.location().z()).isCloseTo(10.5D, within(1.0E-6D));
  }

  @Test
  void aWalkingPunchSendsNothing() {
    learn(3);

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(zombie.location().z()).isEqualTo(2.5D);
  }
}
