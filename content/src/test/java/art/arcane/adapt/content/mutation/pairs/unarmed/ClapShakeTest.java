package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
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

/** Unarmed leading Axes, third ability: Clap Shake strips leaves with a clap. */
class ClapShakeTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillAxes.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private ClapShake learn(int level) {
    bench.ability("unarmed", "axes", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "axes", AbilitySlot.THIRD, ClapShake.class);
  }

  private void canopy(int count) {
    for (int i = 0; i < count; i++) {
      bench.world.set(new BlockPos((i % 3) - 1, SignatureBench.Y + 1 + (i / 9), 2 + ((i / 3) % 3)), FakeBlockState.of("oak_leaves"));
    }
  }

  private int leavesLeft() {
    int left = 0;
    for (int x = -1; x <= 1; x++) {
      for (int y = 1; y <= 4; y++) {
        for (int z = 2; z <= 4; z++) {
          left += bench.world.blockAt(x, SignatureBench.Y + y, z).type().equals(Id.minecraft("oak_leaves")) ? 1 : 0;
        }
      }
    }
    return left;
  }

  @Test
  void aClapIntoLeavesStripsEightAtTheFirstLevel() {
    learn(1);
    canopy(18);

    moves.clap();

    assertThat(leavesLeft()).isEqualTo(10);
  }

  @Test
  void theTopLevelStripsUpToTwentyFour() {
    learn(3);
    canopy(18);

    moves.clap();

    assertThat(leavesLeft()).isZero();
  }

  @Test
  void aClapWithNoLeavesDoesNothing() {
    learn(3);

    moves.clap();

    assertThat(bench.player.heardSounds()).isEmpty();
  }
}
