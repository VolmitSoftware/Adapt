package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.TimeLord;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Chronos, third ability: Spent Hours fills the carried bottle on every enchant. */
class SpentHoursTest {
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
  void anEnchantPoursTenSecondsAtTheFirstLevel() {
    bench.ability("enchanting", "chronos", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("enchanting", "chronos", AbilitySlot.THIRD, SpentHours.class)).isNotNull();
    bench.player.inventory().setItem(4, ChronoTimeBottle.withStoredSeconds(0D));

    enchant();

    assertThat(ChronoTimeBottle.getStoredSeconds(bench.player.inventory().item(4))).isEqualTo(10D);
  }

  @Test
  void theTopLevelPoursThirty() {
    bench.ability("enchanting", "chronos", AbilitySlot.THIRD, 3);
    bench.player.inventory().setItem(4, ChronoTimeBottle.withStoredSeconds(5D));

    enchant();

    assertThat(ChronoTimeBottle.getStoredSeconds(bench.player.inventory().item(4))).isEqualTo(35D);
  }

  @Test
  void withoutABottleNothingIsPoured() {
    bench.ability("enchanting", "chronos", AbilitySlot.THIRD, 3);
    bench.player.inventory().setItem(4, FakeItem.of("glass_bottle"));

    enchant();

    assertThat(bench.player.inventory().item(4).type()).isEqualTo(Id.minecraft("glass_bottle"));
  }

  @Test
  void withoutTimeLordNothingIsPoured() {
    bench.ability("enchanting", "chronos", AbilitySlot.THIRD, 3);
    bench.player.inventory().setItem(4, ChronoTimeBottle.withStoredSeconds(5D));

    Moves.enchant(bench, FakeItem.tool("iron_sword", 250), 0, 5, Map.of(Id.minecraft("sharpness"), 1));

    assertThat(ChronoTimeBottle.getStoredSeconds(bench.player.inventory().item(4))).isEqualTo(5D);
  }

  private void enchant() {
    bench.upgrade("chronos", TimeLord.class, 1);
    Moves.enchant(bench, FakeItem.tool("iron_sword", 250), 0, 5, Map.of(Id.minecraft("sharpness"), 1));
  }
}
