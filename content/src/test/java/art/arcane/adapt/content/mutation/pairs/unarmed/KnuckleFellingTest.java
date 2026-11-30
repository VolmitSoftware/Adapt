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

/** Unarmed leading Axes, first ability: Knuckle Felling fells trees by hand. */
class KnuckleFellingTest {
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

  private KnuckleFelling learn(int level) {
    bench.ability("unarmed", "axes", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "axes", AbilitySlot.FIRST, KnuckleFelling.class);
  }

  private void tree(int height) {
    for (int y = 0; y < height; y++) {
      bench.world.set(new BlockPos(0, SignatureBench.Y + y, 1), FakeBlockState.of("oak_log"));
    }
  }

  @Test
  void aPunchAtTheBaseTakesOneLogIntoTheInventoryAtTheFirstLevel() {
    learn(1);
    tree(5);

    moves.punch(bench.world.blockAt(0, SignatureBench.Y, 1));

    assertThat(bench.player.inventory().contains(Id.minecraft("oak_log"), 1)).isTrue();
    assertThat(bench.world.blockAt(0, SignatureBench.Y + 4, 1).isAir()).isTrue();
  }

  @Test
  void theTopLevelTakesThreeAPunch() {
    learn(3);
    tree(5);

    moves.punch(bench.world.blockAt(0, SignatureBench.Y, 1));

    assertThat(bench.player.inventory().contains(Id.minecraft("oak_log"), 3)).isTrue();
  }

  @Test
  void aTreeTooBigForTheLevelStands() {
    learn(1);
    tree(20);

    moves.punch(bench.world.blockAt(0, SignatureBench.Y, 1));

    assertThat(bench.world.blockAt(0, SignatureBench.Y + 19, 1).isAir()).isFalse();
  }
}
