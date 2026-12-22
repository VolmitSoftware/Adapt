package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.inventory.EnchantOffer;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.event.player.PlayerLootGenerateEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Discovery, first ability: Ruin Table attunes your tables to the treasure of a structure you loot. */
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
  private static final Id FROST_WALKER = Id.minecraft("frost_walker");
  private static final Id PROTECTION = Id.minecraft("protection");

  @Test
  void aChestLootedInAnAncientCityLetsAnyTableOfferSwiftSneak() {
    RuinTable table = learn(1);
    city();
    loot(-30D, 10D, -30D);

    PrepareItemEnchantEvent offers = prepare();
    EnchantItemEvent taken = enchant();

    assertThat(table).isNotNull();
    assertThat(offers.offers().get(1).enchantment()).isEqualTo(SWIFT_SNEAK);
    assertThat(taken.enchantsToAdd()).containsEntry(SWIFT_SNEAK, 1);
  }

  @Test
  void theRuneSetsIntoTheLidOnceTheChestCloses() {
    learn(1);
    city();
    List<AdaptEffectEvent> runes = new ArrayList<>();
    bench.adapt.bus().register(this, AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.type() == AdaptEffectEvent.Type.CUE && Id.adapt("enchanting/ruin_attune").equals(event.cue())) {
        runes.add(event);
      }
    });

    loot(-30D, 10D, -30D);
    assertThat(runes).isEmpty();
    bench.adapt.post(new InventoryCloseEvent(bench.player, InventoryKind.CHEST));
    bench.adapt.post(new InventoryCloseEvent(bench.player, InventoryKind.CHEST));

    assertThat(runes).singleElement().satisfies((AdaptEffectEvent event) -> {
      assertThat(event.location().x()).isEqualTo(-29.5D);
      assertThat(event.location().y()).isEqualTo(11D);
      assertThat(event.location().z()).isEqualTo(-29.5D);
    });
  }

  @Test
  void aTableNearTheCityNeedsNoLooting() {
    learn(3);
    city();

    assertThat(prepare().offers().get(1).enchantment()).isEqualTo(PROTECTION);
  }

  @Test
  void takingTheTreasureSpendsTheCharge() {
    learn(1);
    city();
    loot(-30D, 10D, -30D);
    prepare();
    enchant();

    assertThat(prepare().offers().get(1).enchantment()).isEqualTo(PROTECTION);
  }

  @Test
  void aTableWithoutAttunementKeepsItsOffers() {
    learn(3);

    assertThat(prepare().offers().get(1).enchantment()).isEqualTo(PROTECTION);
  }

  @Test
  void aChestOutsideTheFourStructuresAttunesNothing() {
    learn(3);
    city();
    loot(30D, 10D, 30D);

    assertThat(prepare().offers().get(1).enchantment()).isEqualTo(PROTECTION);
  }

  @Test
  void anotherStructureReplacesTheTreasure() {
    learn(3);
    city();
    igloo();
    loot(-30D, 10D, -30D);
    loot(-30D, 10D, -30D);
    loot(70D, 10D, 70D);

    assertThat(prepare().offers().get(1).enchantment()).isEqualTo(FROST_WALKER);
    enchant();
    assertThat(prepare().offers().get(1).enchantment()).isEqualTo(PROTECTION);
  }

  @Test
  void chargesStopAtTheLevelCap() {
    learn(2);
    city();
    for (int i = 0; i < 4; i++) {
      loot(-30D, 10D, -30D);
    }

    for (int i = 0; i < 2; i++) {
      assertThat(prepare().offers().get(1).enchantment()).isEqualTo(SWIFT_SNEAK);
      enchant();
    }
    assertThat(prepare().offers().get(1).enchantment()).isEqualTo(PROTECTION);
  }

  @Test
  void attunementSurvivesARestart() {
    learn(1);
    city();
    loot(-30D, 10D, -30D);

    bench.restart();
    bench.handler("enchanting", "discovery", AbilitySlot.FIRST, RuinTable.class).getConfig().chanceByLevel = new double[]{1D, 1D, 1D};

    assertThat(prepare().offers().get(1).enchantment()).isEqualTo(SWIFT_SNEAK);
  }

  @Test
  void theEnchantStartsTheCooldownAndThePreparesDoNot() {
    RuinTable table = learn(1);
    PairCooldowns.set(table, 60_000L);
    city();
    loot(-30D, 10D, -30D);

    assertThat(prepare().offers().get(1).enchantment()).isEqualTo(SWIFT_SNEAK);
    assertThat(prepare().offers().get(1).enchantment()).isEqualTo(SWIFT_SNEAK);
    assertThat(bench.ready(table)).isTrue();
    enchant();
    assertThat(bench.ready(table)).isFalse();
  }

  @Test
  void theTopLevelCanTurnEveryOffer() {
    learn(3);
    city();
    loot(-30D, 10D, -30D);

    PrepareItemEnchantEvent offers = prepare();

    for (EnchantOffer offer : offers.offers()) {
      assertThat(offer.enchantment()).isEqualTo(SWIFT_SNEAK);
    }
  }

  @Test
  void puttingTheSameItemBackShowsTheSameOffersUntilTheSeedChanges() {
    RuinTable table = learn(1);
    table.getConfig().chanceByLevel = new double[]{0.5D, 0.5D, 0.5D};
    city();
    loot(-30D, 10D, -30D);
    List<Id> first = shown();

    for (int i = 0; i < 20; i++) {
      assertThat(shown()).isEqualTo(first);
    }
    Set<List<Id>> reseeded = new HashSet<>();
    for (int seed = 1; seed <= 20; seed++) {
      bench.player.setEnchantmentSeed(seed);
      reseeded.add(shown());
    }
    assertThat(reseeded).hasSizeGreaterThan(1);
  }

  private List<Id> shown() {
    return prepare().offers().stream().map(EnchantOffer::enchantment).toList();
  }

  private RuinTable learn(int level) {
    bench.ability("enchanting", "discovery", AbilitySlot.FIRST, level);
    RuinTable table = bench.handler("enchanting", "discovery", AbilitySlot.FIRST, RuinTable.class);
    table.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    return table;
  }

  private void city() {
    bench.world.structuresAt(new ChunkPos(-2, -2), List.of(new GeneratedStructure(Id.minecraft("ancient_city"),
        Id.minecraft("jigsaw"), new Box(-40D, 0D, -40D, -20D, 40D, -20D))));
  }

  private void igloo() {
    bench.world.structuresAt(new ChunkPos(4, 4), List.of(new GeneratedStructure(Id.minecraft("igloo"),
        Id.minecraft("igloo"), new Box(64D, 0D, 64D, 76D, 20D, 76D))));
  }

  private void loot(double x, double y, double z) {
    bench.adapt.post(new PlayerLootGenerateEvent(bench.player, new Loc(bench.world, x, y, z)));
  }

  private PrepareItemEnchantEvent prepare() {
    return Moves.prepare(bench, FakeItem.tool("iron_leggings", 225), new EnchantOffer(PROTECTION, 1, 5),
        new EnchantOffer(PROTECTION, 2, 10), new EnchantOffer(PROTECTION, 3, 20));
  }

  private EnchantItemEvent enchant() {
    return Moves.enchant(bench, FakeItem.tool("iron_leggings", 225), 1, 10, new HashMap<>(Map.of(PROTECTION, 2)));
  }
}
