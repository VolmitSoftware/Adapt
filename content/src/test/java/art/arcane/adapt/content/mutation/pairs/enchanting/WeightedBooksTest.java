package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Kinetics, first ability: Weighted Books turns books into mace enchantments. */
class WeightedBooksTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private static final Id DENSITY = Id.minecraft("density");

  @Test
  void featherFallingBecomesDensityLevelForLevel() {
    bench.ability("enchanting", "kinetics", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("enchanting", "kinetics", AbilitySlot.FIRST, WeightedBooks.class)).isNotNull();

    InventoryClickEvent click = Moves.bookClick(bench, FakeItem.tool("mace", 500), Moves.book("feather_falling", 4));

    assertThat(click.currentItem().enchantments()).containsEntry(DENSITY, 4);
    assertThat(click.cursor().isEmpty()).isTrue();
  }

  @Test
  void theTopLevelReachesTwoPastTheCap() {
    bench.ability("enchanting", "kinetics", AbilitySlot.FIRST, 3);

    InventoryClickEvent click = Moves.bookClick(bench, FakeItem.tool("mace", 500), Moves.book("feather_falling", 9));

    assertThat(click.currentItem().enchantments()).containsEntry(DENSITY, 7);
  }

  @Test
  void aSwordIsLeftToQuickClickEnchant() {
    bench.ability("enchanting", "kinetics", AbilitySlot.FIRST, 3);

    InventoryClickEvent click = Moves.bookClick(bench, FakeItem.tool("iron_sword", 250), Moves.book("feather_falling", 4));

    assertThat(click.isCancelled()).isFalse();
  }
}
