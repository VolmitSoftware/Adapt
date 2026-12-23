package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Enchanting, third ability: Scribed Library remembers enchantments and writes them again. */
class ScribedLibraryTest {
  private static final Id EFFICIENCY = Id.minecraft("efficiency");
  private static final Id MENDING = Id.minecraft("mending");
  private static final Id BOOK = Id.minecraft("book");
  private static final Id LAPIS = Id.minecraft("lapis_lazuli");

  @TempDir
  Path data;

  private CraftingBench craft;
  private BlockRef table;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillEnchanting.class, "enchanting");
    table = craft.bench.world.blockAt(0, 60, 2);
    table.setType(Id.minecraft("crafting_table"), false);
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void anEnchantingTableOfferIsLearnedAtItsLevel() {
    ScribedLibrary library = craft.ability(AbilitySlot.THIRD, 1, ScribedLibrary.class);

    craft.bench.adapt.post(new EnchantItemEvent(craft.bench.player, table, FakeItem.tool("iron_pickaxe", 250), 1,
        Map.of(EFFICIENCY, 3), 2));

    assertThat(library.library(craft.bench.player)).containsExactly(Map.entry(EFFICIENCY, 3));
  }

  @Test
  void theHighestLevelSeenIsKept() {
    ScribedLibrary library = craft.ability(AbilitySlot.THIRD, 1, ScribedLibrary.class);

    ScribedLibrary.learn(craft.bench.player, List.of(Map.entry(EFFICIENCY, 4)));
    ScribedLibrary.learn(craft.bench.player, List.of(Map.entry(EFFICIENCY, 2), Map.entry(Id.minecraft("binding_curse"), 1)));

    assertThat(library.library(craft.bench.player)).containsExactly(Map.entry(EFFICIENCY, 4));
  }

  @Test
  void withoutTheAbilityNothingIsLearned() {
    ScribedLibrary library = craft.ability(AbilitySlot.THIRD, 1, ScribedLibrary.class);
    craft.bench.kit.learn("crafting", "enchanting", AbilitySlot.THIRD, 0);

    ScribedLibrary.learn(craft.bench.player, List.of(Map.entry(EFFICIENCY, 4)));

    assertThat(library.library(craft.bench.player)).isEmpty();
  }

  @Test
  void aWrittenBookCostsLapisAndLevelsAtTheLearnedLevelAndCarriesNoMark() {
    ScribedLibrary library = craft.ability(AbilitySlot.THIRD, 1, ScribedLibrary.class);
    ScribedLibrary.learn(craft.bench.player, List.of(Map.entry(EFFICIENCY, 3)));
    List<AdaptEffectEvent> cues = craft.cues(CraftingPairCues.SCRIBED_LIBRARY);
    PlayerRef player = stock(9, 20);

    boolean written = library.write(player, table, EFFICIENCY, 3);

    assertThat(written).isTrue();
    assertThat(player.level()).isEqualTo(11);
    assertThat(craft.bench.count(LAPIS)).isZero();
    assertThat(craft.bench.count(BOOK)).isZero();
    ItemRef book = first(Id.minecraft("enchanted_book"));
    assertThat(book.storedEnchantments()).containsExactly(Map.entry(EFFICIENCY, 3));
    assertThat(book.data().isEmpty()).isTrue();
    assertThat(cues).singleElement().satisfies((AdaptEffectEvent cue) -> assertThat(cue.location()).isEqualTo(table.center()));
  }

  @Test
  void theTopLevelWritesForLessLapis() {
    ScribedLibrary library = craft.ability(AbilitySlot.THIRD, 3, ScribedLibrary.class);
    ScribedLibrary.learn(craft.bench.player, List.of(Map.entry(EFFICIENCY, 3)));
    PlayerRef player = stock(3, 20);

    assertThat(library.write(player, table, EFFICIENCY, 3)).isTrue();

    assertThat(player.level()).isEqualTo(14);
    assertThat(craft.bench.count(LAPIS)).isZero();
  }

  @Test
  void tooFewLapisWritesNothing() {
    ScribedLibrary library = craft.ability(AbilitySlot.THIRD, 1, ScribedLibrary.class);
    ScribedLibrary.learn(craft.bench.player, List.of(Map.entry(EFFICIENCY, 3)));
    PlayerRef player = stock(8, 20);

    assertThat(library.write(player, table, EFFICIENCY, 3)).isFalse();

    assertThat(craft.bench.count(BOOK)).isEqualTo(1);
    assertThat(player.level()).isEqualTo(20);
  }

  @Test
  void treasureEnchantmentsWriteOnlyFromTheTopLevel() {
    ScribedLibrary library = craft.ability(AbilitySlot.THIRD, 2, ScribedLibrary.class);
    ScribedLibrary.learn(craft.bench.player, List.of(Map.entry(MENDING, 1)));
    PlayerRef player = stock(10, 20);

    assertThat(library.write(player, table, MENDING, 1)).isFalse();
    assertThat(craft.bench.count(BOOK)).isEqualTo(1);

    craft.bench.kit.learn("crafting", "enchanting", AbilitySlot.THIRD, 3);

    assertThat(library.write(player, table, MENDING, 1)).isTrue();
    assertThat(first(Id.minecraft("enchanted_book")).storedEnchantments()).containsExactly(Map.entry(MENDING, 1));
  }

  @Test
  void anEnchantmentNeverLearnedCannotBeWritten() {
    ScribedLibrary library = craft.ability(AbilitySlot.THIRD, 3, ScribedLibrary.class);
    PlayerRef player = stock(10, 20);

    assertThat(library.write(player, table, EFFICIENCY, 3)).isFalse();
  }

  @Test
  void sneakingOnACraftingTableWithABookOpensTheLibrary() {
    ScribedLibrary library = craft.ability(AbilitySlot.THIRD, 1, ScribedLibrary.class);
    ScribedLibrary.learn(craft.bench.player, List.of(Map.entry(EFFICIENCY, 3)));
    craft.bench.player.holding(FakeItem.of("book"));
    craft.bench.player.setSneaking(true);

    PlayerInteractEvent click = craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.RIGHT_CLICK_BLOCK,
        Hand.MAIN_HAND, craft.bench.player.inventory().mainHand(), table, null, null, UseResult.DEFAULT, UseResult.DEFAULT));

    assertThat(click.isCancelled()).isTrue();
    assertThat(library.menu(craft.bench.player, table, 0)).isNotNull();
  }

  @Test
  void withoutABookTheTableOpensAsUsual() {
    craft.ability(AbilitySlot.THIRD, 1, ScribedLibrary.class);
    craft.bench.player.holding(FakeItem.of("stick"));
    craft.bench.player.setSneaking(true);

    PlayerInteractEvent click = craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.RIGHT_CLICK_BLOCK,
        Hand.MAIN_HAND, craft.bench.player.inventory().mainHand(), table, null, null, UseResult.DEFAULT, UseResult.DEFAULT));

    assertThat(click.isCancelled()).isFalse();
  }

  private PlayerRef stock(int lapis, int levels) {
    PlayerRef player = craft.bench.player;
    player.inventory().addItem(CraftingBench.item("book"));
    player.inventory().addItem(CraftingBench.item("lapis_lazuli", lapis));
    player.setLevel(levels);
    return player;
  }

  private ItemRef first(Id type) {
    for (ItemRef item : craft.bench.player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        return item;
      }
    }
    throw new AssertionError("no " + type + " in the inventory");
  }
}
