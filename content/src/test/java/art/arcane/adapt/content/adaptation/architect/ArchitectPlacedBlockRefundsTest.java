package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** A refund or copy is only honoured for the block that was placed, and one broken block pays out once. */
class ArchitectPlacedBlockRefundsTest {
  private static final int Y = 44;
  private static final Id CAKE = Id.minecraft("cake");
  private static final Id DIAMOND_BLOCK = Id.minecraft("diamond_block");
  private static final Id GLASS = Id.minecraft("glass");
  private static final Id OAK = Id.minecraft("oak_planks");
  private static final Id STONE = Id.minecraft("stone");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Builder", 0.5D, Y + 1D, 3.5D);
    adapt = TestAdapt.start(platform, List.of(SkillArchitect.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void lateCancellationKeepsContentsAndTheOriginalEraserClaim() {
    learn(ArchitectDemolition.ID, 1);
    Id chest = Id.minecraft("chest");
    Id diamond = Id.minecraft("diamond");
    BlockRef spot = place(chest);
    FakeInventory inventory = new FakeInventory();
    inventory.setItem(0, new FakeItem(diamond, 3));
    world.blockInventory(spot.pos(), inventory);
    var deny = adapt.bus().register(this, BlockBreakEvent.class, EventPriority.HIGHEST, e -> e.setCancelled(true));

    assertThat(breakAt(spot).isCancelled()).isTrue();
    assertThat(count(chest) + count(diamond)).isZero();
    assertThat(inventory.item(0).amount()).isEqualTo(3);
    deny.unregister();

    assertThat(breakAt(spot).dropItems()).isFalse();
    assertThat(count(chest)).isOne();
    assertThat(count(diamond)).isEqualTo(3);
    assertThat(inventory.item(0).isEmpty()).isTrue();
  }

  @Test
  void glassUsesOneReplacementWithoutBreakingTheSameBlockTwice() {
    learn(ArchitectGlass.ID, 1);
    BlockRef spot = place(GLASS);
    var deny = adapt.bus().register(this, BlockBreakEvent.class, EventPriority.HIGHEST, e -> e.setCancelled(true));

    assertThat(breakAt(spot).isCancelled()).isTrue();
    assertThat(spot.type()).isEqualTo(GLASS);
    assertThat(count(GLASS) + dropped(GLASS)).isZero();
    deny.unregister();

    assertThat(breakAt(spot).dropItems()).isFalse();
    assertThat(count(GLASS) + dropped(GLASS)).isOne();
  }

  @Test
  void erasingAnEmptiedShulkerCannotBringBackItsOldContents() {
    learn(ArchitectDemolition.ID, 1);
    FakeItem box = FakeItem.of("purple_shulker_box");
    box.setContainerContents(List.of(FakeItem.of("diamond")));
    BlockRef spot = place(box.type(), box);
    world.blockInventory(spot.pos(), new FakeInventory());

    breakAt(spot);

    assertThat(count(box.type())).isOne();
    ItemRef returned = player.inventory().contents().stream().filter(i -> i != null && box.type().equals(i.type())).findFirst().orElseThrow();
    assertThat(returned.containerContents().orElseThrow()).allMatch(ItemRef::isEmpty);
  }

  @Test
  void eraserPaysNothingForADifferentBlockStandingWhereTheMarkedOneWas() {
    learn(ArchitectDemolition.ID, 1);
    BlockRef spot = place(DIAMOND_BLOCK);
    world.set(spot.x(), spot.y(), spot.z(), "gravel");

    BlockBreakEvent broken = breakAt(spot);

    assertThat(count(DIAMOND_BLOCK)).isZero();
    assertThat(broken.dropItems()).isTrue();
  }

  @Test
  void eraserForgetsABlockAPistonMovedEvenWhenTheSameTypeReturns() {
    learn(ArchitectDemolition.ID, 1);
    BlockRef spot = place(DIAMOND_BLOCK);
    adapt.post(new BlockPistonEvent(world.blockAt(spot.x() - 1, Y, spot.z()), BlockFace.EAST, true, List.of(spot)));
    world.set(spot.x(), spot.y(), spot.z(), "diamond_block");

    BlockBreakEvent broken = breakAt(spot);

    assertThat(count(DIAMOND_BLOCK)).isZero();
    assertThat(broken.dropItems()).isTrue();
  }

  @Test
  void glassBrokenByHandWithTheEraserAndSilkTouchGlassComesBackOnce() {
    learn(ArchitectDemolition.ID, 1);
    learn(ArchitectGlass.ID, 1);
    BlockRef spot = place(GLASS);
    player.holding(FakeItem.empty());

    breakAt(spot);

    assertThat(count(GLASS) + dropped(GLASS)).isEqualTo(1);
  }

  @Test
  void anElevatorBrokenWithTheEraserComesBackOnce() {
    learn(ArchitectDemolition.ID, 1);
    ArchitectElevator elevator = learn(ArchitectElevator.ID, 1);
    ItemRef item = elevator.getElevatorItem();
    BlockRef spot = place(item.type(), item);

    breakAt(spot);

    assertThat(count(item.type()) + dropped(item.type())).isEqualTo(1);
  }

  @Test
  void scaffoldMovedByAPistonLeavesAnotherPlayersBlockAlone() {
    learn(ArchitectScaffolder.ID, 1);
    player.setSneaking(true);
    BlockRef spot = place(OAK);
    player.setSneaking(false);
    adapt.post(new BlockPistonEvent(world.blockAt(spot.x() - 1, Y, spot.z()), BlockFace.EAST, true, List.of(spot)));
    world.set(spot.x(), spot.y(), spot.z(), "oak_planks");
    int before = count(OAK);

    platform.scheduler().advance(20 * 120);

    assertThat(spot.type()).isEqualTo(OAK);
    assertThat(count(OAK)).isEqualTo(before);
  }

  @Test
  void aDissolvedScaffoldTakesItsBlockDataWithIt() {
    learn(ArchitectScaffolder.ID, 1);
    player.setSneaking(true);
    BlockRef spot = place(OAK);
    spot.data().set(DataKey.adapt("elevator", DataCodecs.INT), 8);

    platform.scheduler().advance(20 * 120);

    assertThat(spot.isAir()).isTrue();
    assertThat(spot.hasData()).isFalse();
  }

  @Test
  void aScaffoldCakeEatenBeforeItDissolvesRefundsNothing() {
    learn(ArchitectScaffolder.ID, 1);
    player.setSneaking(true);
    BlockRef spot = placeCake();
    player.setSneaking(false);
    eatSixSlices(spot);

    platform.scheduler().advance(20 * 120);

    assertThat(spot.isAir()).isTrue();
    assertThat(count(CAKE) + dropped(CAKE)).isZero();
  }

  @Test
  void anUneatenScaffoldCakeStillComesBack() {
    learn(ArchitectScaffolder.ID, 1);
    player.setSneaking(true);
    placeCake();
    player.setSneaking(false);

    platform.scheduler().advance(20 * 120);

    assertThat(count(CAKE) + dropped(CAKE)).isEqualTo(1);
  }

  @Test
  void theEraserPaysNothingForAnEatenCake() {
    learn(ArchitectDemolition.ID, 1);
    BlockRef spot = placeCake();
    eatSixSlices(spot);

    BlockBreakEvent broken = breakAt(spot);

    assertThat(count(CAKE) + dropped(CAKE)).isZero();
    assertThat(broken.dropItems()).isTrue();
  }

  @Test
  void theWandFaceSkipsASourceReplacedAfterThePreview() {
    ArchitectPlacement placement = learn(ArchitectPlacement.ID, 1);
    player.setSneaking(true);
    for (int replacedX = -1; replacedX <= 1; replacedX++) {
      for (int replacedZ = -1; replacedZ <= 1; replacedZ++) {
        if (replacedX == 0 && replacedZ == 0) {
          continue;
        }
        for (int x = -1; x <= 1; x++) {
          for (int z = -1; z <= 1; z++) {
            world.set(x, Y, z, "stone");
            world.set(x, Y + 1, z, "air");
          }
        }
        BlockRef source = world.blockAt(0, Y, 0);
        placement.runPlayerViewport(BlockFace.UP, source, STONE, player);
        world.set(replacedX, Y, replacedZ, "diamond_block");
        BlockRef placed = world.set(0, Y + 1, 0, "stone").blockAt(0, Y + 1, 0);
        player.holding(new FakeItem(STONE, 9));

        adapt.post(new BlockPlaceEvent(player, placed, FakeBlockState.of("air"), source, player.inventory().mainHand(),
            Hand.MAIN_HAND));
        platform.scheduler().advance(3);

        assertThat(world.blockAt(replacedX, Y + 1, replacedZ).isAir()).isTrue();
      }
    }
  }

  @Test
  void heldBlocksThatCarryDataHaveNoPlainPlacedState() {
    ArchitectElevator elevator = learn(ArchitectElevator.ID, 1);
    FakeItem fullBox = new FakeItem(Id.minecraft("shulker_box"), 1);
    fullBox.store(new FakeItem(Id.minecraft("diamond"), 64));
    FakeItem renamed = new FakeItem(STONE, 1);
    renamed.setDisplayName("Keystone");

    assertThat(ArchitectBuilds.placedState(elevator.getElevatorItem())).isNull();
    assertThat(ArchitectBuilds.placedState(fullBox)).isNull();
    assertThat(ArchitectBuilds.placedState(new FakeItem(Id.minecraft("shulker_box"), 1))).isNotNull();
    assertThat(ArchitectBuilds.placedState(renamed)).isNotNull();
    assertThat(ArchitectBuilds.placedState(new FakeItem(STONE, 1))).isNotNull();
  }

  @Test
  void reachPlacementRefusesAShulkerBoxHoldingItems() {
    ArchitectPlacement owner = learn(ArchitectPlacement.ID, 1);
    FakeItem fullBox = new FakeItem(Id.minecraft("shulker_box"), 1);
    fullBox.store(new FakeItem(Id.minecraft("diamond"), 64));
    player.holding(fullBox);
    BlockRef spot = world.blockAt(0, Y + 1, 0);
    world.set(0, Y, 0, "stone");

    assertThat(ArchitectReach.placeHeld(owner, player, spot)).isFalse();
    assertThat(spot.isAir()).isTrue();
    assertThat(player.inventory().mainHand().amount()).isEqualTo(1);
    assertThat(player.inventory().mainHand().storedItems()).hasSize(1);
  }

  @SuppressWarnings("unchecked")
  private <A> A learn(Id id, int level) {
    Object adaptation = registry.getAdaptation(id);
    profile.getData().getSkillLine("architect").setAdaptation((Adaptation<?>) adaptation, level);
    return (A) adaptation;
  }

  private BlockRef place(Id type) {
    return place(type, new FakeItem(type, 1));
  }

  private BlockRef place(Id type, ItemRef item) {
    world.set(0, Y - 1, 0, "stone");
    BlockPos pos = new BlockPos(0, Y, 0);
    world.set(pos, new FakeBlockState(type));
    BlockRef spot = world.blockAt(0, Y, 0);
    player.holding(item);
    adapt.post(new BlockPlaceEvent(player, spot, FakeBlockState.of("air"), world.blockAt(0, Y - 1, 0), item.copy(),
        Hand.MAIN_HAND));
    player.holding(FakeItem.empty());
    return spot;
  }

  private BlockRef placeCake() {
    world.set(0, Y - 1, 0, "stone");
    BlockPos pos = new BlockPos(0, Y, 0);
    world.set(pos, new FakeBlockState(CAKE, Map.of("bites", "0")));
    BlockRef spot = world.blockAt(0, Y, 0);
    FakeItem cake = new FakeItem(CAKE, 1);
    player.holding(cake);
    adapt.post(new BlockPlaceEvent(player, spot, FakeBlockState.of("air"), world.blockAt(0, Y - 1, 0), cake.copy(),
        Hand.MAIN_HAND));
    player.holding(FakeItem.empty());
    return spot;
  }

  /** Eating a slice changes the cake's bites and fires no break or place event. */
  private void eatSixSlices(BlockRef spot) {
    world.set(new BlockPos(spot.x(), spot.y(), spot.z()), new FakeBlockState(CAKE, Map.of("bites", "6")));
  }

  private BlockBreakEvent breakAt(BlockRef spot) {
    BlockBreakEvent broken = adapt.post(new BlockBreakEvent(player, spot, true, 0));
    platform.scheduler().advance(2);
    return broken;
  }

  private int count(Id type) {
    int count = 0;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        count += item.amount();
      }
    }
    return count;
  }

  private int dropped(Id type) {
    int count = 0;
    for (FakeItemEntity entity : world.items()) {
      if (entity.item().type().equals(type)) {
        count += entity.item().amount();
      }
    }
    return count;
  }
}
