package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.Id;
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

/** Unarmed leading Architect, second ability: Breach Charge smashes through placed blocks. */
class BreachChargeTest {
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

  private BreachCharge learn(int level) {
    bench.ability("unarmed", "architect", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "architect", AbilitySlot.SECOND, BreachCharge.class);
  }

  private void wall() {
    moves.place(0, SignatureBench.Y, 1, "bricks");
    moves.place(0, SignatureBench.Y + 1, 1, "bricks");
    moves.place(0, SignatureBench.Y, 2, "bricks");
    moves.place(0, SignatureBench.Y + 1, 2, "bricks");
  }

  @Test
  void aChargeIntoPlacedBlocksBreaksThreeIntoTheInventoryAtTheFirstLevel() {
    learn(1);
    wall();
    bench.player.setSprinting(true);

    moves.punch(bench.world.blockAt(0, SignatureBench.Y, 1));

    assertThat(bench.player.inventory().contains(Id.minecraft("bricks"), 3)).isTrue();
    assertThat(bench.world.blockAt(0, SignatureBench.Y + 1, 2).isAir()).isFalse();
  }

  @Test
  void theTopLevelBreaksTheWholeWall() {
    learn(3);
    wall();
    bench.player.setSprinting(true);

    moves.punch(bench.world.blockAt(0, SignatureBench.Y, 1));

    assertThat(bench.player.inventory().contains(Id.minecraft("bricks"), 4)).isTrue();
  }

  @Test
  void aWalkingPunchBreaksNothing() {
    learn(3);
    wall();

    moves.punch(bench.world.blockAt(0, SignatureBench.Y, 1));

    assertThat(bench.world.blockAt(0, SignatureBench.Y, 1).isAir()).isFalse();
  }
}
