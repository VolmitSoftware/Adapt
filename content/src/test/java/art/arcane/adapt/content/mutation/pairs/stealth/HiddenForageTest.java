package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Herbalism, third ability: Hidden Forage feeds you for crouched kills among plants. */
class HiddenForageTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillHerbalism.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aCrouchedKillInTallGrassFeedsTwoMoreAtTheFirstLevel() {
    int umbral = umbralFood();
    bench.kit.learn("stealth", "herbalism", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "herbalism", AbilitySlot.THIRD, HiddenForage.class)).isNotNull();
    grass();

    assertThat(food()).isEqualTo(umbral + 2);
  }

  @Test
  void theTopLevelFeedsFourMore() {
    int umbral = umbralFood();
    bench.kit.learn("stealth", "herbalism", AbilitySlot.THIRD, 3);
    grass();

    assertThat(food()).isEqualTo(umbral + 4);
  }

  @Test
  void aKillInTheOpenFeedsNothingMore() {
    int umbral = umbralFood();
    bench.kit.learn("stealth", "herbalism", AbilitySlot.THIRD, 3);

    assertThat(food()).isEqualTo(umbral);
  }

  /** What Umbral Recovery alone feeds, on a mutated player who has not learned the ability. */
  private int umbralFood() {
    bench.kit.mutate("stealth", "herbalism");
    return food();
  }

  private int food() {
    bench.player.setSneaking(true);
    bench.player.setFoodLevel(6);
    bench.player.setSaturation(0F);
    PairTests.kill(bench);
    bench.advance(1);
    return bench.player.foodLevel() - 6;
  }

  private void grass() {
    bench.world.set(new BlockPos(0, SignatureBench.Y, 0), FakeBlockState.of("tall_grass"));
  }
}
