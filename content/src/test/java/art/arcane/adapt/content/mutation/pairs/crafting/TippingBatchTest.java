package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Ranged, second ability: Tipping Batch tips more arrows per potion. */
class TippingBatchTest {
  private static final Id TIPPED = Id.minecraft("tipped_arrow");

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillRanged.class, "ranged");
    craft.bench.player.inventory().addItem(CraftingBench.item("arrow", 40));
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void onePotionTipsSixteenAtTheFirstLevel() {
    craft.ability(AbilitySlot.SECOND, 1, TippingBatch.class);

    CraftItemEvent e = craft.complete(tip());

    assertThat(e.currentItem().amount()).isEqualTo(8);
    assertThat(e.currentItem().amount() + craft.bench.count(TIPPED)).isEqualTo(16);
    assertThat(craft.bench.count(Id.minecraft("arrow"))).isEqualTo(32);
  }

  @Test
  void theTopLevelTipsThirtyTwo() {
    craft.ability(AbilitySlot.SECOND, 3, TippingBatch.class);

    CraftItemEvent e = craft.complete(tip());
    assertThat(e.currentItem().amount() + craft.bench.count(TIPPED)).isEqualTo(32);
    assertThat(craft.bench.count(Id.minecraft("arrow"))).isEqualTo(16);
  }

  @Test
  void aRefusedBatchDoesNotSpendTheExtraArrows() {
    craft.ability(AbilitySlot.SECOND, 1, TippingBatch.class);
    tip().setCancelled(true);
    craft.bench.advance(2);

    assertThat(craft.bench.count(Id.minecraft("arrow"))).isEqualTo(40);
    assertThat(craft.bench.count(TIPPED)).isZero();
  }

  @Test
  void anUncollectedResultNeitherTipsNorConsumesExtraArrows() {
    craft.ability(AbilitySlot.SECOND, 3, TippingBatch.class);
    CraftItemEvent click = tip();
    craft.bench.advance(1);

    assertThat(click.currentItem().amount()).isEqualTo(8);
    assertThat(craft.bench.count(Id.minecraft("arrow"))).isEqualTo(40);
    assertThat(craft.bench.count(TIPPED)).isZero();
  }

  @Test
  void withoutTheAbilityEightAreTipped() {
    craft.mutateOnly();

    assertThat(tip().currentItem().amount()).isEqualTo(8);
  }

  private CraftItemEvent tip() {
    return craft.craft(CraftingBench.item("tipped_arrow", 8), TIPPED);
  }
}
