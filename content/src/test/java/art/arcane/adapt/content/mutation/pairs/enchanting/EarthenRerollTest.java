package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Excavation, third ability: Earthen Reroll pays Offer Reroll in clay or mud. */
class EarthenRerollTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillExcavation.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void threeClayBallsRerollTheTableAtTheFirstLevel() {
    bench.ability("enchanting", "excavation", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("enchanting", "excavation", AbilitySlot.THIRD, EarthenReroll.class)).isNotNull();
    bench.player.inventory().setItem(5, new FakeItem(Id.minecraft("clay_ball"), 6));
    int seed = bench.player.enchantmentSeed();

    assertThat(Moves.sneakClickTable(bench).isCancelled()).isTrue();

    assertThat(bench.player.enchantmentSeed()).isNotEqualTo(seed);
    assertThat(bench.count(Id.minecraft("clay_ball"))).isEqualTo(3);
  }

  @Test
  void theTopLevelTakesOneMud() {
    bench.ability("enchanting", "excavation", AbilitySlot.THIRD, 3);
    bench.player.inventory().setItem(5, new FakeItem(Id.minecraft("mud"), 3));

    Moves.sneakClickTable(bench);

    assertThat(bench.count(Id.minecraft("mud"))).isEqualTo(2);
  }

  @Test
  void tooLittleClayLeavesTheTableAlone() {
    bench.ability("enchanting", "excavation", AbilitySlot.THIRD, 1);
    bench.player.inventory().setItem(5, new FakeItem(Id.minecraft("clay_ball"), 2));
    int seed = bench.player.enchantmentSeed();

    assertThat(Moves.sneakClickTable(bench).isCancelled()).isFalse();
    assertThat(bench.player.enchantmentSeed()).isEqualTo(seed);
  }
}
