package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Enchanting, second ability: Unpicked Runes returns enchantments as books by level. */
class UnpickedRunesTest {
  private static final Id UNBREAKING = Id.minecraft("unbreaking");
  private static final Id MENDING = Id.minecraft("mending");
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final Id CURSE = Id.minecraft("binding_curse");
  private static final DataKey<Byte> FARMED = DataKey.adapt("farmed", DataCodecs.BYTE);

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillEnchanting.class, "enchanting");
    SalvageRecipes.add(craft.bench.platform);
    SalvageRecipes.addChestplate(craft.bench.platform);
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void theFirstLevelReturnsTheHighestEnchantmentAtFullLevelAndTheMaterials() {
    craft.ability(AbilitySlot.SECOND, 1, UnpickedRunes.class);
    craft.dropAhead(enchantedBlock());

    craft.sneakUse(FakeItem.tool("shears", 238));

    assertThat(craft.bench.count(Id.minecraft("iron_ingot"))).isEqualTo(4);
    assertThat(books()).containsExactly(Map.of(UNBREAKING, 3));
  }

  @Test
  void theSecondLevelReturnsTheTwoHighest() {
    craft.ability(AbilitySlot.SECOND, 2, UnpickedRunes.class);
    craft.dropAhead(enchantedBlock());

    craft.sneakUse(FakeItem.tool("shears", 238));

    assertThat(books()).containsExactlyInAnyOrder(Map.of(UNBREAKING, 3), Map.of(SHARPNESS, 2));
  }

  @Test
  void theTopLevelReturnsEveryEnchantmentAndCursesVanish() {
    craft.ability(AbilitySlot.SECOND, 3, UnpickedRunes.class);
    craft.dropAhead(enchantedBlock());

    craft.sneakUse(FakeItem.tool("shears", 238));

    assertThat(books()).containsExactlyInAnyOrder(Map.of(UNBREAKING, 3), Map.of(SHARPNESS, 2), Map.of(MENDING, 1));
  }

  @Test
  void aTakeApartPlaysItsOwnCue() {
    craft.ability(AbilitySlot.SECOND, 1, UnpickedRunes.class);
    List<AdaptEffectEvent> cues = craft.cues(CraftingPairCues.UNPICKED_RUNE);
    craft.dropAhead(enchantedBlock());

    craft.sneakUse(FakeItem.tool("shears", 238));

    assertThat(cues).hasSize(1);
  }

  @Test
  void aForgedRaiseComesBackUnraisedAndTheLibraryLearnsItUnraised() {
    EtchedReforge reforge = craft.ability(AbilitySlot.FIRST, 3, EtchedReforge.class);
    craft.bench.kit.learn("crafting", "enchanting", AbilitySlot.SECOND, 3);
    craft.bench.kit.learn("crafting", "enchanting", AbilitySlot.THIRD, 1);
    ScribedLibrary library = craft.bench.handler("crafting", "enchanting", AbilitySlot.THIRD, ScribedLibrary.class);
    ItemRef book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(UNBREAKING, 2);
    book.setStoredEnchantment(MENDING, 1);
    ItemRef raised = reforge.etched(book, Forging.mark(FakeItem.tool("iron_chestplate", 240), 30), FakeItem.of("iron_ingot"), 3);
    assertThat(raised.enchantments().get(UNBREAKING) + raised.enchantments().get(MENDING)).isEqualTo(4);
    craft.dropAhead(raised);

    craft.sneakUse(FakeItem.tool("shears", 238));

    assertThat(books()).containsExactlyInAnyOrder(Map.of(UNBREAKING, 2), Map.of(MENDING, 1));
    assertThat(library.library(craft.bench.player)).containsEntry(UNBREAKING, 2).containsEntry(MENDING, 1);
  }

  @Test
  void aPieceFromAFarmedMobIsRefused() {
    craft.ability(AbilitySlot.SECOND, 3, UnpickedRunes.class);
    ItemRef bow = enchantedBlock();
    bow.data().set(FARMED, (byte) 1);
    craft.dropAhead(bow);

    craft.sneakUse(FakeItem.tool("shears", 238));

    assertThat(craft.bench.count(Id.minecraft("iron_block"))).isEqualTo(1);
    assertThat(books()).isEmpty();
  }

  @Test
  void aCatchFromTheWaterIsTaggedAndRefused() {
    craft.ability(AbilitySlot.SECOND, 3, UnpickedRunes.class);
    ItemRef rod = FakeItem.tool("fishing_rod", 64);
    rod.setEnchantment(UNBREAKING, 3);
    ItemEntityRef caught = craft.dropAhead(rod);
    ItemEntityRef hook = craft.dropAhead(FakeItem.of("stick"));

    craft.bench.adapt.post(new PlayerFishEvent(craft.bench.player, caught, hook, PlayerFishEvent.State.CAUGHT_FISH, 1));

    assertThat(UnpickedRunes.refused(caught.item())).isTrue();
    ItemRef block = enchantedBlock();
    block.data().set(DataKey.adapt("fished", DataCodecs.BYTE), (byte) 1);
    craft.clearDrops();
    craft.dropAhead(block);

    craft.sneakUse(FakeItem.tool("shears", 238));

    assertThat(craft.bench.count(Id.minecraft("iron_block"))).isEqualTo(1);
    assertThat(books()).isEmpty();
  }

  @Test
  void theTagSurvivesAChestAndACopy() {
    ItemRef tagged = enchantedBlock();
    tagged.data().set(FARMED, (byte) 1);
    FakeContainer chest = new FakeContainer(9);

    chest.setItem(4, tagged);

    assertThat(UnpickedRunes.refused(chest.item(4))).isTrue();
    assertThat(UnpickedRunes.refused(chest.item(4).copy())).isTrue();
    assertThat(UnpickedRunes.refused(enchantedBlock())).isFalse();
  }

  @Test
  void aBookIsNeverUnpicked() {
    craft.ability(AbilitySlot.SECOND, 3, UnpickedRunes.class);
    ItemRef book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(MENDING, 1);
    craft.dropAhead(book);

    craft.sneakUse(FakeItem.tool("shears", 238));

    assertThat(books()).containsExactly(Map.of(MENDING, 1));
    assertThat(craft.bench.count(Id.minecraft("enchanted_book"))).isEqualTo(1);
  }

  @Test
  void withConfirmationOnTheFirstClickOnlyAsks() {
    craft.ability(AbilitySlot.SECOND, 1, UnpickedRunes.class);
    craft.learn("crafting", "crafting/deconstruction", 1, CraftingDeconstruction.class);
    craft.bench.profile.getData().getPreferences().set(CraftingDeconstruction.ID.toString(), "confirmation", "ON");
    ItemRef block = CraftingBench.item("iron_block");
    block.setEnchantment(MENDING, 1);
    craft.dropAhead(block);

    craft.sneakUse(FakeItem.tool("shears", 238));

    assertThat(craft.bench.count(Id.minecraft("iron_block"))).isEqualTo(1);
    assertThat(craft.bench.count(Id.minecraft("iron_ingot"))).isZero();

    craft.sneakUse(craft.bench.player.inventory().mainHand());

    assertThat(craft.bench.count(Id.minecraft("iron_block"))).isZero();
    assertThat(craft.bench.count(Id.minecraft("iron_ingot"))).isEqualTo(4);
  }

  @Test
  void aPlainPieceIsLeftToDeconstruction() {
    craft.ability(AbilitySlot.SECOND, 3, UnpickedRunes.class);
    craft.dropAhead(CraftingBench.item("iron_block"));

    craft.sneakUse(FakeItem.tool("shears", 238));

    assertThat(craft.bench.count(Id.minecraft("iron_block"))).isEqualTo(1);
  }

  private static ItemRef enchantedBlock() {
    ItemRef block = CraftingBench.item("iron_block");
    block.setEnchantment(UNBREAKING, 3);
    block.setEnchantment(SHARPNESS, 2);
    block.setEnchantment(MENDING, 1);
    block.setEnchantment(CURSE, 1);
    return block;
  }

  private List<Map<Id, Integer>> books() {
    List<Map<Id, Integer>> found = new ArrayList<>();
    for (FakeItemEntity item : craft.bench.world.items()) {
      if (item.isValid() && item.item().type().equals(Id.minecraft("enchanted_book"))) {
        found.add(item.item().storedEnchantments());
      }
    }
    return found;
  }
}
