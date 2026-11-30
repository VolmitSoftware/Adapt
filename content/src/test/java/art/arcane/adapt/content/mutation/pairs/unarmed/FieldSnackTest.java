package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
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

/** Unarmed leading Herbalism, second ability: Field Snack eats a crop on Second Wind. */
class FieldSnackTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillHerbalism.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private FieldSnack learn(int level) {
    bench.ability("unarmed", "herbalism", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "herbalism", AbilitySlot.SECOND, FieldSnack.class);
  }

  @Test
  void aBareHandKillEatsACropFromTheInventory() {
    learn(1);
    bench.player.setFoodLevel(4);
    bench.player.inventory().setItem(5, FakeItem.of("carrot"));

    moves.kill(zombie);
    bench.advance(1);

    assertThat(bench.count(Id.minecraft("carrot"))).isZero();
    assertThat(bench.player.foodLevel()).isGreaterThanOrEqualTo(6);
  }

  @Test
  void theTopLevelRefillsFourMore() {
    learn(3);
    bench.player.setFoodLevel(16);
    bench.player.inventory().setItem(5, FakeItem.of("carrot"));

    moves.kill(zombie);
    bench.advance(1);

    assertThat(bench.player.foodLevel()).isEqualTo(20);
  }

  @Test
  void withoutACropNothingIsEaten() {
    learn(3);
    bench.player.setFoodLevel(4);
    bench.player.inventory().setItem(5, FakeItem.of("stick"));

    moves.kill(zombie);

    assertThat(bench.count(Id.minecraft("stick"))).isEqualTo(1);
  }
}
