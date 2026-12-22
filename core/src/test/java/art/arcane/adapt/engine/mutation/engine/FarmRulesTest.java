package art.arcane.adapt.engine.mutation.engine;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.world.GrownLedger;
import art.arcane.adapt.api.world.LootPort;
import art.arcane.adapt.engine.data.BlockStorePort;
import art.arcane.adapt.engine.data.OwnedPlacementsTest;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeLoot;
import art.arcane.adapt.testkit.FakePlacements;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FarmRulesTest {
  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakeWorld world;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    world = platform.world();
    adapt = TestAdapt.start(platform);
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    AdaptPorts.install(BlockStorePort.class, new OwnedPlacementsTest.MemoryBlockStore());
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(BlockStorePort.class);
    AdaptPorts.uninstall(WorldDataPort.class);
    adapt.close();
  }

  @Test
  void theDropsOfATaggedVictimReadFarmed() {
    FakeLiving victim = new FakeLiving(Id.minecraft("zombie"), new Loc(world, 0, 64, 0));
    FarmRules.tagFarmed(victim);
    EntityDeathEvent death = death(victim);

    new FarmRules.FarmedDrops().on(death);

    assertThat(death.drops()).allMatch(FarmRules::farmedItem);
  }

  @Test
  void theDropsOfAnUntaggedVictimAndOtherItemsReadNatural() {
    FakeLiving victim = new FakeLiving(Id.minecraft("zombie"), new Loc(world, 0, 64, 0));
    EntityDeathEvent death = death(victim);

    new FarmRules.FarmedDrops().on(death);

    assertThat(death.drops()).noneMatch(FarmRules::farmedItem);
    assertThat(FarmRules.farmedItem(null)).isFalse();
    assertThat(FarmRules.farmedItem(FakeItem.empty())).isFalse();
  }

  @Test
  void aGrownCropIsAFarmedHarvest() {
    BlockRef crop = world.set(1, 64, 1, "carrots").blockAt(1, 64, 1);
    assertThat(FarmRules.farmedHarvest(crop)).isFalse();

    GrownLedger.markGrown(crop);

    assertThat(FarmRules.farmedHarvest(crop)).isTrue();
  }

  @Test
  void lootTablesRollThroughTheCurrentPortWithLootingAndBrushOnce() {
    Id zombie = Id.minecraft("entities/zombie");
    Id ruin = Id.minecraft("archaeology/trail_ruins_common");
    BlockRef gravel = world.set(3, 60, 3, "suspicious_gravel").blockAt(3, 60, 3);
    FakeLiving victim = new FakeLiving(Id.minecraft("zombie"), new Loc(world, 0, 64, 0));
    try (FakeLoot loot = FakeLoot.install()) {
      loot.table(zombie, new FakeItem(Id.minecraft("rotten_flesh"), 1)).mob(Id.minecraft("zombie"), zombie)
          .table(ruin, new FakeItem(Id.minecraft("brick"), 1)).container(gravel, ruin);

      assertThat(LootPort.current().available()).isTrue();
      assertThat(LootPort.current().rollMob(victim, null, 0)).hasSize(1);
      assertThat(LootPort.current().rollMob(victim, null, 3)).hasSize(4);
      assertThat(LootPort.current().lootTable(gravel)).isEqualTo(ruin);
      assertThat(LootPort.current().rollBrush(gravel, null)).extracting(ItemRef::type).containsExactly(Id.minecraft("brick"));
      assertThat(LootPort.current().rollBrush(gravel, null)).isEmpty();
      assertThat(LootPort.current().roll(zombie, new Loc(world, 0, 64, 0), null, 0)).hasSize(1);
      assertThat(loot.rolled()).containsExactly(zombie, zombie, zombie, zombie, zombie, ruin, zombie);
    }
    assertThat(LootPort.current()).isSameAs(LootPort.NONE);
  }

  private static EntityDeathEvent death(FakeLiving victim) {
    List<ItemRef> drops = List.of(new FakeItem(Id.minecraft("rotten_flesh"), 2), new FakeItem(Id.minecraft("iron_ingot"), 1));
    return new EntityDeathEvent(victim, null, null, null, DamageCause.ENTITY_ATTACK, drops, 5);
  }
}
