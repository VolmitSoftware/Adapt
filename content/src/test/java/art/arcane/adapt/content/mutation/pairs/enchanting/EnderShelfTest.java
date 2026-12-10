package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.inventory.EnchantOffer;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Rift, first ability: Ender Shelf counts ender chest books as bookshelves. */
class EnderShelfTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillRift.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void sixBooksCountAsThreeShelves() {
    bench.ability("enchanting", "rift", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("enchanting", "rift", AbilitySlot.FIRST, EnderShelf.class)).isNotNull();
    store(6);

    assertThat(offerCost()).isEqualTo(8);
  }

  @Test
  void theFirstLevelCountsAtMostSixShelves() {
    bench.ability("enchanting", "rift", AbilitySlot.FIRST, 1);
    store(20);

    assertThat(offerCost()).isEqualTo(11);
  }

  @Test
  void aPrepareRefiredWithinTheCooldownKeepsTheBoost() {
    bench.ability("enchanting", "rift", AbilitySlot.FIRST, 1);
    PairCooldowns.set(bench.handler("enchanting", "rift", AbilitySlot.FIRST, EnderShelf.class), 60_000L);
    store(6);
    offerCost();

    assertThat(offerCost()).isEqualTo(8);
  }

  @Test
  void theCooldownStartsWhenTheItemIsEnchanted() {
    bench.ability("enchanting", "rift", AbilitySlot.FIRST, 1);
    PairCooldowns.set(bench.handler("enchanting", "rift", AbilitySlot.FIRST, EnderShelf.class), 60_000L);
    store(6);
    offerCost();
    Moves.enchant(bench, FakeItem.tool("iron_pickaxe", 250), 0, 8, new HashMap<>(Map.of(Id.minecraft("efficiency"), 1)));

    assertThat(offerCost()).isEqualTo(5);
  }

  @Test
  void anEnchantFromAnEmptyChestStartsNoCooldown() {
    bench.ability("enchanting", "rift", AbilitySlot.FIRST, 1);
    EnderShelf shelf = bench.handler("enchanting", "rift", AbilitySlot.FIRST, EnderShelf.class);
    PairCooldowns.set(shelf, 60_000L);

    assertThat(offerCost()).isEqualTo(5);
    Moves.enchant(bench, FakeItem.tool("iron_pickaxe", 250), 0, 5, new HashMap<>(Map.of(Id.minecraft("efficiency"), 1)));
    assertThat(bench.ready(shelf)).isTrue();
  }

  @Test
  void anEmptyChestAddsNothing() {
    bench.ability("enchanting", "rift", AbilitySlot.FIRST, 3);

    assertThat(offerCost()).isEqualTo(5);
  }

  private void store(int books) {
    for (int i = 0; i < books; i++) {
      bench.player.enderChest().setItem(i, Moves.book("unbreaking", 1));
    }
  }

  private int offerCost() {
    return Moves.prepare(bench, FakeItem.tool("iron_pickaxe", 250), new EnchantOffer(Id.minecraft("efficiency"), 1, 5))
        .offers().getFirst().cost();
  }
}
