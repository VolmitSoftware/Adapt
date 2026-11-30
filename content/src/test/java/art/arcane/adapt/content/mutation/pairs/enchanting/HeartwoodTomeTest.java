package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Axes, first ability: Heartwood Tome charges the off hand book from chopped logs. */
class HeartwoodTomeTest {
  private static final Id SHARPNESS = Id.minecraft("sharpness");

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
  void sixtyLogsAtTheFirstLevelRaiseTheBookOneLevel() {
    bench.ability("enchanting", "axes", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("enchanting", "axes", AbilitySlot.FIRST, HeartwoodTome.class)).isNotNull();
    bench.player.inventory().setOffHand(book());

    chop(59);
    assertThat(bench.player.inventory().offHand().storedEnchantments().get(SHARPNESS)).isEqualTo(1);
    chop(1);

    assertThat(bench.player.inventory().offHand().storedEnchantments().get(SHARPNESS)).isEqualTo(2);
  }

  @Test
  void theTopLevelFillsTheBookInThirtyLogs() {
    bench.ability("enchanting", "axes", AbilitySlot.FIRST, 3);
    bench.player.inventory().setOffHand(book());

    chop(30);

    assertThat(bench.player.inventory().offHand().storedEnchantments().get(SHARPNESS)).isEqualTo(2);
  }

  @Test
  void stoneAndAnUnlearnedSlotLeaveTheBookAlone() {
    bench.kit.mutate("enchanting", "axes");
    bench.player.inventory().setOffHand(book());
    chop(60);
    assertThat(bench.player.inventory().offHand().storedEnchantments().get(SHARPNESS)).isEqualTo(1);

    bench.kit.learn("enchanting", "axes", AbilitySlot.FIRST, 3);
    for (int i = 0; i < 60; i++) {
      bench.world.set(0, SignatureBench.Y - 1, 2, "stone");
      bench.breakBlock(bench.world.blockAt(0, SignatureBench.Y - 1, 2));
    }
    assertThat(bench.player.inventory().offHand().storedEnchantments().get(SHARPNESS)).isEqualTo(1);
  }

  private void chop(int logs) {
    for (int i = 0; i < logs; i++) {
      bench.world.set(0, SignatureBench.Y, 2, "oak_log");
      bench.breakBlock(bench.world.blockAt(0, SignatureBench.Y, 2));
    }
  }

  private static ItemRef book() {
    FakeItem book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(SHARPNESS, 1);
    return book;
  }
}
