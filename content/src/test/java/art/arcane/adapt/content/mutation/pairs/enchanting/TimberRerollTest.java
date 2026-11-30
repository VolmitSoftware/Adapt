package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Axes, second ability: Timber Reroll pays Offer Reroll in logs. */
class TimberRerollTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillAxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void sixteenLogsRerollTheTableAtTheFirstLevel() {
    bench.ability("enchanting", "axes", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("enchanting", "axes", AbilitySlot.SECOND, TimberReroll.class)).isNotNull();
    bench.player.inventory().setItem(5, new FakeItem(Id.minecraft("oak_log"), 20));
    int seed = bench.player.enchantmentSeed();

    assertThat(Moves.sneakClickTable(bench).isCancelled()).isTrue();

    assertThat(bench.player.enchantmentSeed()).isNotEqualTo(seed);
    assertThat(bench.count(Id.minecraft("oak_log"))).isEqualTo(4);
  }

  @Test
  void theTopLevelTakesEightLogs() {
    bench.ability("enchanting", "axes", AbilitySlot.SECOND, 3);
    bench.player.inventory().setItem(5, new FakeItem(Id.minecraft("birch_log"), 20));

    Moves.sneakClickTable(bench);

    assertThat(bench.count(Id.minecraft("birch_log"))).isEqualTo(12);
  }

  @Test
  void planksDoNotPay() {
    bench.ability("enchanting", "axes", AbilitySlot.SECOND, 3);
    bench.player.inventory().setItem(5, new FakeItem(Id.minecraft("oak_planks"), 64));

    assertThat(Moves.sneakClickTable(bench).isCancelled()).isFalse();
  }
}
