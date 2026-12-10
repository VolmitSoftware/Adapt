package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillHerbalism;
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

/** Enchanting leading Herbalism, first ability: Verdant Table counts a garden as bookshelves. */
class VerdantTableTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillHerbalism.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void sixFlowersCountAsThreeShelves() {
    bench.ability("enchanting", "herbalism", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("enchanting", "herbalism", AbilitySlot.FIRST, VerdantTable.class)).isNotNull();
    plant(6);

    assertThat(offerCost()).isEqualTo(8);
  }

  @Test
  void theFirstLevelCountsAtMostEightShelves() {
    bench.ability("enchanting", "herbalism", AbilitySlot.FIRST, 1);
    plant(24);

    assertThat(offerCost()).isEqualTo(13);
  }

  @Test
  void aBareTableGetsNothing() {
    bench.ability("enchanting", "herbalism", AbilitySlot.FIRST, 3);

    assertThat(offerCost()).isEqualTo(5);
  }

  @Test
  void theGardenShowsOnEveryPrepareAndOnlyTheEnchantStartsTheCooldown() {
    bench.ability("enchanting", "herbalism", AbilitySlot.FIRST, 1);
    VerdantTable table = bench.handler("enchanting", "herbalism", AbilitySlot.FIRST, VerdantTable.class);
    PairCooldowns.set(table, 60_000L);
    plant(6);

    assertThat(offerCost()).isEqualTo(8);
    assertThat(offerCost()).isEqualTo(8);
    assertThat(bench.ready(table)).isTrue();
    enchant();
    assertThat(bench.ready(table)).isFalse();
  }

  @Test
  void anEnchantFromABareTableStartsNoCooldown() {
    bench.ability("enchanting", "herbalism", AbilitySlot.FIRST, 1);
    VerdantTable table = bench.handler("enchanting", "herbalism", AbilitySlot.FIRST, VerdantTable.class);
    PairCooldowns.set(table, 60_000L);

    assertThat(offerCost()).isEqualTo(5);
    enchant();
    assertThat(bench.ready(table)).isTrue();
  }

  private void plant(int flowers) {
    int planted = 0;
    for (int dx = -3; dx <= 3 && planted < flowers; dx++) {
      for (int dz = -3; dz <= 3 && planted < flowers; dz++) {
        if (dx != 0 || dz != 0) {
          bench.world.set(2 + dx, SignatureBench.Y, dz, "poppy");
          planted++;
        }
      }
    }
  }

  private int offerCost() {
    Moves.table(bench);
    return Moves.prepare(bench, FakeItem.tool("iron_pickaxe", 250), new EnchantOffer(Id.minecraft("efficiency"), 1, 5))
        .offers().getFirst().cost();
  }

  private void enchant() {
    Moves.enchant(bench, FakeItem.tool("iron_pickaxe", 250), 0, 8, new HashMap<>(Map.of(Id.minecraft("efficiency"), 1)));
  }
}
