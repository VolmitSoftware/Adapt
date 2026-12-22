package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Enchanting, first ability: a table enchant that missed Fortune binds Fortune into the pickaxe. */
class BookBoundPickTest {
  private static final Id RAW_IRON = Id.minecraft("raw_iron");
  private static final Map<Id, Integer> OFFER = Map.of(Id.minecraft("efficiency"), 3, Id.minecraft("unbreaking"), 2);

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeItem pickaxe;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillEnchanting.class));
    bench.kit.mutate("pickaxe", "enchanting");
    pickaxe = PickaxeKit.pickaxe(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aTopRowEnchantWithoutFortuneBindsFortuneThree() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.FIRST, 3);
    enchant(2, OFFER);

    dig();

    assertThat(held().data().get(BookBoundPick.BOUND_FORTUNE)).isEqualTo(3);
    assertThat(held().data().get(BookBoundPick.BOUND_ORES)).isEqualTo(287);
  }

  @Test
  void theBoundFortuneMultipliesTheDrops() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.FIRST, 3);
    enchant(2, OFFER);

    for (int dig = 0; dig < 40; dig++) {
      dig();
    }

    assertThat(bench.count(RAW_IRON)).isGreaterThan(40);
  }

  @Test
  void theLevelCapsTheBoundFortune() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.FIRST, 1);
    enchant(2, OFFER);

    dig();

    assertThat(held().data().get(BookBoundPick.BOUND_FORTUNE)).isEqualTo(1);
    assertThat(held().data().get(BookBoundPick.BOUND_ORES)).isEqualTo(143);
  }

  @Test
  void eachOreSpendsOneBoundCharge() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.FIRST, 2);
    enchant(0, OFFER);

    dig();
    dig();
    dig();

    assertThat(held().data().get(BookBoundPick.BOUND_ORES)).isEqualTo(69);
  }

  @Test
  void anEmptyBindingIsUntouched() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.FIRST, 3);
    bench.handler("pickaxe", "enchanting", AbilitySlot.FIRST, BookBoundPick.class).getConfig().oresPerLevelByLevel =
        new int[]{1, 1, 1};
    enchant(0, OFFER);
    dig();
    int before = bench.count(RAW_IRON);

    for (int dig = 0; dig < 20; dig++) {
      dig();
    }

    assertThat(bench.count(RAW_IRON) - before).isEqualTo(20);
    assertThat(held().data().has(BookBoundPick.BOUND_ORES)).isFalse();
  }

  @Test
  void anOfferThatRolledFortuneBindsNothing() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.FIRST, 3);
    enchant(2, Map.of(Id.minecraft("fortune"), 3));

    dig();

    assertThat(held().data().has(BookBoundPick.BOUND_ORES)).isFalse();
  }

  @Test
  void aGrindstonedPickaxeLosesItsBinding() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.FIRST, 3);
    enchant(2, OFFER);
    dig();
    ItemRef ground = held();
    ground.removeEnchantment(Id.minecraft("efficiency"));
    ground.removeEnchantment(Id.minecraft("unbreaking"));
    bench.player.holding(ground);
    int before = bench.count(RAW_IRON);

    for (int dig = 0; dig < 20; dig++) {
      dig();
    }

    assertThat(bench.count(RAW_IRON) - before).isEqualTo(20);
    assertThat(held().data().has(BookBoundPick.BOUND_ORES)).isFalse();
  }

  @Test
  void aSilkTouchPickaxeIsUntouched() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.FIRST, 3);
    enchant(2, OFFER);
    dig();
    ItemRef silk = held();
    silk.setEnchantment(Id.minecraft("silk_touch"), 1);
    bench.player.holding(silk);

    dig();

    assertThat(held().data().get(BookBoundPick.BOUND_ORES)).isEqualTo(287);
  }

  @Test
  void aPlacedOreSpendsNothing() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.FIRST, 3);
    enchant(2, OFFER);
    dig();
    BlockRef ore = bench.world.set(3, 60, 3, "iron_ore").blockAt(3, 60, 3);
    PlacedBlocks placed = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(ore, null);

      dig(ore);
    } finally {
      placed.uninstall();
    }

    assertThat(held().data().get(BookBoundPick.BOUND_ORES)).isEqualTo(287);
  }

  @Test
  void withoutATableEnchantNothingIsLent() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.FIRST, 3);
    FakeItem book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(Id.minecraft("fortune"), 3);
    bench.player.inventory().setItem(20, book);

    for (int dig = 0; dig < 20; dig++) {
      dig();
    }

    assertThat(bench.count(RAW_IRON)).isEqualTo(20);
  }

  /** Takes the table offer in {@code button}'s row: the event, then the enchantments land on the pickaxe. */
  private void enchant(int button, Map<Id, Integer> enchants) {
    BlockRef table = bench.world.set(5, 60, 5, "enchanting_table").blockAt(5, 60, 5);
    bench.adapt.post(new EnchantItemEvent(bench.player, table, pickaxe, button, enchants, button + 1));
    enchants.forEach(pickaxe::setEnchantment);
  }

  private ItemRef held() {
    return bench.player.inventory().mainHand();
  }

  private void dig() {
    dig(bench.world.set(3, 60, 3, "iron_ore").blockAt(3, 60, 3));
  }

  private void dig(BlockRef ore) {
    List<ItemEntityRef> items = new ArrayList<>();
    items.add(bench.world.createItemEntity(ore.center().position(), FakeItem.of("raw_iron")));
    bench.adapt.post(new BlockDropItemEvent(bench.player, ore, FakeBlockState.of("iron_ore"), items));
  }
}
