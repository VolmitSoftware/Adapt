package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.inventory.EnchantOffer;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.GeneratedStructure;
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

/** Enchanting leading Discovery, first ability: Ruin Table offers a nearby structure's treasure enchantment. */
class RuinTableTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private static final Id SWIFT_SNEAK = Id.minecraft("swift_sneak");

  @Test
  void aTableByAnAncientCityOffersSwiftSneakAndTheEnchantAddsIt() {
    bench.ability("enchanting", "discovery", AbilitySlot.FIRST, 1);
    RuinTable table = bench.handler("enchanting", "discovery", AbilitySlot.FIRST, RuinTable.class);
    table.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    city();

    PrepareItemEnchantEvent offers = prepare();
    EnchantItemEvent taken = Moves.enchant(bench, FakeItem.tool("iron_leggings", 225), 1, 10, new HashMap<>(Map.of(Id.minecraft("protection"), 2)));

    assertThat(offers.offers().get(1).enchantment()).isEqualTo(SWIFT_SNEAK);
    assertThat(taken.enchantsToAdd()).containsEntry(SWIFT_SNEAK, 1);
  }

  @Test
  void theEnchantStartsTheCooldownAndThePreparesDoNot() {
    bench.ability("enchanting", "discovery", AbilitySlot.FIRST, 1);
    RuinTable table = bench.handler("enchanting", "discovery", AbilitySlot.FIRST, RuinTable.class);
    table.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    PairCooldowns.set(table, 60_000L);
    city();

    assertThat(prepare().offers().get(1).enchantment()).isEqualTo(SWIFT_SNEAK);
    assertThat(prepare().offers().get(1).enchantment()).isEqualTo(SWIFT_SNEAK);
    assertThat(bench.ready(table)).isTrue();
    Moves.enchant(bench, FakeItem.tool("iron_leggings", 225), 1, 10, new HashMap<>(Map.of(Id.minecraft("protection"), 2)));
    assertThat(bench.ready(table)).isFalse();
  }

  @Test
  void theTopLevelCanTurnEveryOffer() {
    bench.ability("enchanting", "discovery", AbilitySlot.FIRST, 3);
    bench.handler("enchanting", "discovery", AbilitySlot.FIRST, RuinTable.class).getConfig().chanceByLevel = new double[]{0D, 0D, 1D};
    city();

    PrepareItemEnchantEvent offers = prepare();

    for (EnchantOffer offer : offers.offers()) {
      assertThat(offer.enchantment()).isEqualTo(SWIFT_SNEAK);
    }
  }

  @Test
  void aTableFarFromStructuresKeepsItsOffers() {
    bench.ability("enchanting", "discovery", AbilitySlot.FIRST, 3);
    bench.handler("enchanting", "discovery", AbilitySlot.FIRST, RuinTable.class).getConfig().chanceByLevel = new double[]{1D, 1D, 1D};

    assertThat(prepare().offers().get(1).enchantment()).isEqualTo(Id.minecraft("protection"));
  }

  private void city() {
    bench.world.structuresAt(new ChunkPos(0, 0), List.of(new GeneratedStructure(Id.minecraft("ancient_city"),
        Id.minecraft("jigsaw"), new Box(-40D, 0D, -40D, -20D, 40D, -20D))));
  }

  private PrepareItemEnchantEvent prepare() {
    return Moves.prepare(bench, FakeItem.tool("iron_leggings", 225), new EnchantOffer(Id.minecraft("protection"), 1, 5),
        new EnchantOffer(Id.minecraft("protection"), 2, 10), new EnchantOffer(Id.minecraft("protection"), 3, 20));
  }
}
