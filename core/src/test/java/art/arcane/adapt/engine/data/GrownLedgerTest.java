package art.arcane.adapt.engine.data;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.world.GrownLedger;
import art.arcane.adapt.engine.mutation.engine.FarmRules;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlacements;
import art.arcane.adapt.testkit.FakePlayer;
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

class GrownLedgerTest {
  private static final Id TOOL = Id.adapt("architect_wand");

  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakeWorld world;
  private FakePlayer player;
  private OwnedPlacementsTest.MemoryBlockStore store;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Farmer", 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform);
    store = new OwnedPlacementsTest.MemoryBlockStore();
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    AdaptPorts.install(BlockStorePort.class, store);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(BlockStorePort.class);
    AdaptPorts.uninstall(WorldDataPort.class);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aGrownCropIsAFarmedHarvestUntilItIsBroken() {
    BlockRef crop = world.set(2, 64, 0, "wheat").blockAt(2, 64, 0);
    assertThat(GrownLedger.isGrown(crop)).isFalse();
    assertThat(FarmRules.farmedHarvest(crop)).isFalse();

    GrownLedger.markGrown(crop);

    assertThat(GrownLedger.isGrown(crop)).isTrue();
    assertThat(FarmRules.farmedHarvest(crop)).isTrue();

    assertThat(platform.protection().attemptBreak(player, crop)).isTrue();
    platform.scheduler().advance(2);
    world.set(2, 64, 0, "wheat");
    assertThat(GrownLedger.isGrown(crop)).isFalse();
  }

  @Test
  void aBonemealStampMarksTheCropGrown() {
    BlockRef crop = world.set(2, 64, 0, "carrots").blockAt(2, 64, 0);

    XpProvenance.recordBonemeal(crop);

    assertThat(GrownLedger.isGrown(crop)).isTrue();
    assertThat(FarmRules.farmedHarvest(crop)).isTrue();
  }

  @Test
  void aGrownMarkEndsWhenTheBlockBecomesAnotherType() {
    BlockRef crop = world.set(2, 64, 0, "oak_sapling").blockAt(2, 64, 0);
    GrownLedger.markGrown(crop);

    world.set(2, 64, 0, "oak_log");

    assertThat(GrownLedger.isGrown(crop)).isFalse();
  }

  @Test
  void aBuildRecordKeepsThePaidShareForARefund() {
    BlockRef block = world.set(4, 64, 0, "stone_bricks").blockAt(4, 64, 0);
    ItemRef paid = new FakeItem(Id.minecraft("stone_bricks"), 3);

    GrownLedger.recordBuild(block, player.uuid(), TOOL, List.of(paid));

    GrownLedger.Build build = GrownLedger.build(block);
    assertThat(build).isNotNull();
    assertThat(build.owner()).isEqualTo(player.uuid());
    assertThat(build.tool()).isEqualTo(TOOL);
    assertThat(build.paid()).hasSize(1);
    assertThat(build.paid().getFirst().type()).isEqualTo(Id.minecraft("stone_bricks"));
    assertThat(build.paid().getFirst().amount()).isEqualTo(3);

    GrownLedger.forget(block);

    assertThat(GrownLedger.build(block)).isNull();
  }

  @Test
  void aBuildRecordSurvivesTheBlockBeingMarkedAndEndsOnBreak() {
    BlockRef block = world.set(4, 64, 0, "glass").blockAt(4, 64, 0);
    art.arcane.adapt.engine.xp.XpProvenance.recordPlacement(block, player);
    GrownLedger.recordBuild(block, player.uuid(), TOOL, List.of());

    assertThat(GrownLedger.build(block)).isNotNull();
    assertThat(GrownLedger.build(block).paid()).isEmpty();

    assertThat(platform.protection().attemptBreak(player, block)).isTrue();
    platform.scheduler().advance(2);

    assertThat(GrownLedger.build(block)).isNull();
    assertThat(store.size()).isZero();
  }
}
