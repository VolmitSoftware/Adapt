package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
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

/** Unarmed leading Architect, third ability: Quiet Room speeds Meditation inside a hut. */
class QuietRoomTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillArchitect.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private QuietRoom learn(int level) {
    bench.ability("unarmed", "architect", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "architect", AbilitySlot.THIRD, QuietRoom.class);
  }

  private void hut(int sides) {
    int[][] cells = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    for (int i = 0; i < Math.min(4, sides); i++) {
      moves.place(cells[i][0], SignatureBench.Y, cells[i][1], "oak_planks");
    }
    if (sides > 4) {
      moves.place(0, SignatureBench.Y + 2, 0, "oak_planks");
    }
  }

  @Test
  void aClosedHutBuildsHalfAgainAsFastAtTheFirstLevel() {
    QuietRoom room = learn(1);
    hut(4);
    moves.meditate();
    double before = bench.player.absorption();

    room.onTick();

    assertThat(bench.player.absorption() - before).isCloseTo(0.25D, within(1.0E-9D));
  }

  @Test
  void theTopLevelNeedsOnlyThreeSidesAndDoublesTheGain() {
    QuietRoom room = learn(3);
    hut(3);
    moves.meditate();
    double before = bench.player.absorption();

    room.onTick();

    assertThat(bench.player.absorption() - before).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void threeSidesAreNotEnoughAtTheFirstLevel() {
    QuietRoom room = learn(1);
    hut(3);
    moves.meditate();
    double before = bench.player.absorption();

    room.onTick();

    assertThat(bench.player.absorption()).isEqualTo(before);
  }
}
