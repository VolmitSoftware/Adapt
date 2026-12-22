package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.inventory.EnchantOffer;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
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

/** Enchanting leading Seaborne, first ability: Drowned Library powers a sunken table with sea blocks. */
class DrownedLibraryTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillSeaborne.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private static final List<Id> WATER = List.of(Id.minecraft("respiration"), Id.minecraft("depth_strider"),
      Id.minecraft("riptide"), Id.minecraft("loyalty"), Id.minecraft("luck_of_the_sea"), Id.minecraft("lure"));

  @Test
  void fourPrismarineCountAsFourShelvesAtTheFirstLevel() {
    bench.ability("enchanting", "seaborne", AbilitySlot.FIRST, 1);
    bench.handler("enchanting", "seaborne", AbilitySlot.FIRST, DrownedLibrary.class).getConfig().weightByLevel = new double[]{1D, 1D, 1D};
    sink(4);

    assertThat(prepare().offers().getFirst().cost()).isEqualTo(9);
  }

  @Test
  void aStrongLeanTurnsTheOfferAndTheEnchantAddsIt() {
    bench.ability("enchanting", "seaborne", AbilitySlot.FIRST, 3);
    bench.handler("enchanting", "seaborne", AbilitySlot.FIRST, DrownedLibrary.class).getConfig().weightByLevel = new double[]{1.0E9D, 1.0E9D, 1.0E9D};
    sink(0);

    Id offered = prepare().offers().getFirst().enchantment();
    EnchantItemEvent taken = Moves.enchant(bench, FakeItem.tool("iron_helmet", 165), 0, 5, new HashMap<>(Map.of(Id.minecraft("protection"), 1)));

    assertThat(WATER).contains(offered);
    assertThat(taken.enchantsToAdd()).containsKey(offered);
  }

  @Test
  void aDryTableIsLeftAlone() {
    bench.ability("enchanting", "seaborne", AbilitySlot.FIRST, 3);
    Moves.table(bench);
    bench.world.set(3, SignatureBench.Y, 0, "prismarine");

    assertThat(prepare().offers().getFirst().cost()).isEqualTo(5);
  }

  @Test
  void theSeaBlocksShowOnEveryPrepareAndOnlyTheEnchantStartsTheCooldown() {
    bench.ability("enchanting", "seaborne", AbilitySlot.FIRST, 1);
    DrownedLibrary library = bench.handler("enchanting", "seaborne", AbilitySlot.FIRST, DrownedLibrary.class);
    library.getConfig().weightByLevel = new double[]{1D, 1D, 1D};
    PairCooldowns.set(library, 60_000L);
    sink(4);

    assertThat(prepare().offers().getFirst().cost()).isEqualTo(9);
    assertThat(prepare().offers().getFirst().cost()).isEqualTo(9);
    assertThat(bench.ready(library)).isTrue();
    enchant();
    assertThat(bench.ready(library)).isFalse();
  }

  @Test
  void anEnchantFromADryTableStartsNoCooldown() {
    bench.ability("enchanting", "seaborne", AbilitySlot.FIRST, 1);
    DrownedLibrary library = bench.handler("enchanting", "seaborne", AbilitySlot.FIRST, DrownedLibrary.class);
    PairCooldowns.set(library, 60_000L);
    Moves.table(bench);
    bench.world.set(3, SignatureBench.Y, 0, "prismarine");

    assertThat(prepare().offers().getFirst().cost()).isEqualTo(5);
    enchant();
    assertThat(bench.ready(library)).isTrue();
  }

  private void enchant() {
    Moves.enchant(bench, FakeItem.tool("iron_helmet", 165), 0, 7, new HashMap<>(Map.of(Id.minecraft("protection"), 1)));
  }

  private void sink(int prismarine) {
    Moves.table(bench);
    bench.world.set(2, SignatureBench.Y + 1, 0, "water");
    int[] xs = {0, 1, 3, 4};
    for (int i = 0; i < prismarine; i++) {
      bench.world.set(xs[i], SignatureBench.Y, 1, "prismarine");
    }
  }

  private PrepareItemEnchantEvent prepare() {
    return bench.adapt.post(new PrepareItemEnchantEvent(bench.player, bench.world.blockAt(2, SignatureBench.Y, 0),
        FakeItem.tool("iron_helmet", 165), 0, List.of(new EnchantOffer(Id.minecraft("protection"), 1, 5))));
  }
}
