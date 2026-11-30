package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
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

/** Enchanting leading Chronos, first ability: Aged Tomes charges carried books over time. */
class AgedTomesTest {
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
  private static final Id SHARPNESS = Id.minecraft("sharpness");

  @Test
  void aCarriedBookAgesIntoTheNextLevel() throws InterruptedException {
    bench.ability("enchanting", "chronos", AbilitySlot.FIRST, 3);
    AgedTomes tomes = bench.handler("enchanting", "chronos", AbilitySlot.FIRST, AgedTomes.class);
    tomes.setInterval(50L);
    tomes.getConfig().ageMillisByLevel = new long[]{1L, 1L, 1L};
    tomes.getConfig().chargeShareByLevel = new double[]{1D, 1D, 1D};
    bench.player.inventory().setItem(7, Moves.book("sharpness", 1));

    assertThat(levelWithin(6_000L)).isEqualTo(2);
  }

  @Test
  void theDefaultTopLevelAgesEveryTenMinutes() {
    bench.ability("enchanting", "chronos", AbilitySlot.FIRST, 3);
    AgedTomes tomes = bench.handler("enchanting", "chronos", AbilitySlot.FIRST, AgedTomes.class);

    assertThat(PairAbility.byLevel(tomes.getConfig().ageMillisByLevel, 3)).isEqualTo(600_000L);
  }

  @Test
  void anUnlearnedPlayerKeepsTheBookAsItIs() throws InterruptedException {
    bench.kit.mutate("enchanting", "chronos");
    bench.player.inventory().setItem(7, Moves.book("sharpness", 1));

    assertThat(levelWithin(1_000L)).isEqualTo(1);
  }

  private int levelWithin(long millis) throws InterruptedException {
    long until = System.currentTimeMillis() + millis;
    while (System.currentTimeMillis() < until) {
      bench.advance(1);
      if (bench.player.inventory().item(7).storedEnchantments().get(SHARPNESS) > 1) {
        break;
      }
      Thread.sleep(10L);
    }
    return bench.player.inventory().item(7).storedEnchantments().get(SHARPNESS);
  }
}
