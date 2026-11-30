package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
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

/** Unarmed leading Nether, first ability: Flint Knuckles ignites at a combo and feeds on burning targets. */
class FlintKnucklesTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillNether.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private FlintKnuckles learn(int level) {
    bench.ability("unarmed", "nether", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "nether", AbilitySlot.FIRST, FlintKnuckles.class);
  }

  @Test
  void theFourthComboHitSetsTheTargetOnFireAtTheFirstLevel() {
    learn(1);

    moves.combo(zombie, 1, 3);
    assertThat(zombie.fireTicks()).isZero();
    moves.combo(zombie, 1, 1);

    assertThat(zombie.fireTicks()).isPositive();
  }

  @Test
  void theTopLevelFeedsOnEveryPunchOnABurningTarget() {
    learn(3);
    bench.player.setFoodLevel(10);
    zombie.setFireTicks(100);

    moves.combo(zombie, 1, 2);

    assertThat(bench.player.foodLevel()).isEqualTo(12);
  }

  @Test
  void withoutUnbrokenComboNothingIgnites() {
    learn(3);

    for (int i = 0; i < 4; i++) {
      bench.kit.hit(bench.player, zombie, 1D, false);
    }

    assertThat(zombie.fireTicks()).isZero();
  }
}
