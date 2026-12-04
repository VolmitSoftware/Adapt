package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.TimeLord;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Chronos, second ability: Fate Glimpse rerolls the table for bottled time. */
class FateGlimpseTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillChronos.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void aRerollCostsThirtySecondsAtTheFirstLevel() {
    bench.ability("enchanting", "chronos", AbilitySlot.SECOND, 1);
    bench.upgrade("chronos", TimeLord.class, 1);
    assertThat(bench.handler("enchanting", "chronos", AbilitySlot.SECOND, FateGlimpse.class)).isNotNull();
    bench.player.inventory().setOffHand(ChronoTimeBottle.withStoredSeconds(100D));
    int seed = bench.player.enchantmentSeed();

    assertThat(Moves.sneakClickTable(bench).isCancelled()).isTrue();

    assertThat(bench.player.enchantmentSeed()).isNotEqualTo(seed);
    assertThat(ChronoTimeBottle.getStoredSeconds(bench.player.inventory().offHand())).isEqualTo(70D);
  }

  @Test
  void theTopLevelCostsTen() {
    bench.ability("enchanting", "chronos", AbilitySlot.SECOND, 3);
    bench.upgrade("chronos", TimeLord.class, 1);
    bench.player.inventory().setOffHand(ChronoTimeBottle.withStoredSeconds(100D));

    Moves.sneakClickTable(bench);

    assertThat(ChronoTimeBottle.getStoredSeconds(bench.player.inventory().offHand())).isEqualTo(90D);
  }

  @Test
  void anEmptyBottleRerollsNothing() {
    bench.ability("enchanting", "chronos", AbilitySlot.SECOND, 1);
    bench.upgrade("chronos", TimeLord.class, 1);
    bench.player.inventory().setOffHand(ChronoTimeBottle.withStoredSeconds(5D));

    assertThat(Moves.sneakClickTable(bench).isCancelled()).isFalse();
  }

  @Test
  void withoutTimeLordTheTableIsNotRerolled() {
    bench.ability("enchanting", "chronos", AbilitySlot.SECOND, 1);
    bench.player.inventory().setOffHand(ChronoTimeBottle.withStoredSeconds(100D));

    assertThat(Moves.sneakClickTable(bench).isCancelled()).isFalse();
    assertThat(ChronoTimeBottle.getStoredSeconds(bench.player.inventory().offHand())).isEqualTo(100D);
  }
}
