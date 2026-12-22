package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChalkWandItem.Mode;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Architect, second ability: Bill of Materials feeds Architect builds from storage and sorts blocks back. */
class BillOfMaterialsTest {
  private static final Id STONE = Id.minecraft("stone");
  private static final Id OAK = Id.minecraft("oak_planks");
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private CraftingBench craft;
  private SignatureBench bench;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillArchitect.class, "architect");
    bench = craft.bench;
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aChalkFillWithNothingCarriedDrawsTheBlocksFromAChestInRange() {
    craft.ability(AbilitySlot.SECOND, 1, BillOfMaterials.class);
    BlockRef chest = chest(3, 0, new FakeItem(STONE, 20));
    guide(10);
    bench.player.inventory().setOffHand(new FakeItem(STONE, 1));

    fill();

    assertThat(bench.placed(STONE, row(10))).isEqualTo(10);
    assertThat(chest.container().item(0).amount()).isEqualTo(11);
    assertThat(bench.count(STONE)).isZero();
  }

  @Test
  void aBuildDrawingFromAChestPlaysItsOwnCue() {
    craft.ability(AbilitySlot.SECOND, 1, BillOfMaterials.class);
    chest(3, 0, new FakeItem(STONE, 20));
    List<AdaptEffectEvent> cues = craft.cues(CraftingPairCues.BILL_OF_MATERIALS);

    ItemRef drawn = payment().take(FakeItem.of("stone"));

    assertThat(drawn).isNotNull();
    assertThat(cues).hasSize(1);
  }

  @Test
  void aChestBeyondLevelOneRangeIsRefused() {
    craft.ability(AbilitySlot.SECOND, 1, BillOfMaterials.class);
    BlockRef far = chest(30, 0, new FakeItem(STONE, 5));

    assertThat(payment().take(FakeItem.of("stone"))).isNull();
    assertThat(far.container().item(0).amount()).isEqualTo(5);
  }

  @Test
  void levelThreeReachesAChestThirtyBlocksAway() {
    craft.ability(AbilitySlot.SECOND, 3, BillOfMaterials.class);
    BlockRef far = chest(30, 0, new FakeItem(STONE, 5));

    assertThat(payment().take(FakeItem.of("stone"))).isNotNull();
    assertThat(far.container().item(0).amount()).isEqualTo(4);
  }

  @Test
  void aContainerThePlayerCannotOpenIsSkipped() {
    craft.ability(AbilitySlot.SECOND, 1, BillOfMaterials.class);
    BlockRef locked = chest(3, 0, new FakeItem(STONE, 5));
    BlockRef open = chest(6, 0, new FakeItem(STONE, 5));
    Protector claim = new DenyChestAt(3);
    AdaptApi.protection().register(claim);
    try {
      assertThat(payment().take(FakeItem.of("stone"))).isNotNull();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(locked.container().item(0).amount()).isEqualTo(5);
    assertThat(open.container().item(0).amount()).isEqualTo(4);
  }

  @Test
  void aContainerAnotherPlayerHasOpenIsSkipped() {
    craft.ability(AbilitySlot.SECOND, 1, BillOfMaterials.class);
    BlockRef viewed = chest(3, 0, new FakeItem(STONE, 5));
    FakePlayer other = bench.platform.player("Looker", 2.5D, Y, 0.5D);
    bench.adapt.join(other);
    other.openContainer(viewed);

    assertThat(payment().take(FakeItem.of("stone"))).isNull();
    assertThat(viewed.container().item(0).amount()).isEqualTo(5);
  }

  @Test
  void theEnderChestIsUsedBeforeTheContainers() {
    craft.ability(AbilitySlot.SECOND, 1, BillOfMaterials.class);
    BlockRef chest = chest(3, 0, new FakeItem(STONE, 5));
    bench.player.enderChest().setItem(0, new FakeItem(STONE, 2));

    payment().take(FakeItem.of("stone"));

    assertThat(bench.player.enderChest().item(0).amount()).isEqualTo(1);
    assertThat(chest.container().item(0).amount()).isEqualTo(5);
  }

  @Test
  void whatTheInventoryHoldsIsSpentFirst() {
    craft.ability(AbilitySlot.SECOND, 1, BillOfMaterials.class);
    BlockRef chest = chest(3, 0, new FakeItem(STONE, 5));
    bench.player.inventory().setItem(12, new FakeItem(STONE, 1));

    payment().take(FakeItem.of("stone"));

    assertThat(bench.count(STONE)).isZero();
    assertThat(chest.container().item(0).amount()).isEqualTo(5);
  }

  @Test
  void aRefusedPlacementGivesTheReservedBlockBackToItsChest() {
    craft.ability(AbilitySlot.SECOND, 1, BillOfMaterials.class);
    BlockRef chest = chest(3, 0, new FakeItem(STONE, 5));
    ArchitectSupplyPayment payment = payment();
    ItemRef drawn = payment.take(FakeItem.of("stone"));
    assertThat(chest.container().item(0).amount()).isEqualTo(4);

    payment.giveBack(drawn);

    assertThat(chest.container().item(0).amount()).isEqualTo(5);
    assertThat(bench.count(STONE)).isZero();
  }

  @Test
  void aStairIsNeverCutFromABaseBlock() {
    craft.ability(AbilitySlot.SECOND, 3, BillOfMaterials.class);
    BlockRef chest = chest(3, 0, new FakeItem(STONE, 5));

    assertThat(payment().take(FakeItem.of("stone_stairs"))).isNull();
    assertThat(chest.container().item(0).amount()).isEqualTo(5);
  }

  @Test
  void withoutTheMutationNothingIsDrawn() {
    BlockRef chest = chest(3, 0, new FakeItem(STONE, 5));

    assertThat(payment().take(FakeItem.of("stone"))).isNull();
    assertThat(chest.container().item(0).amount()).isEqualTo(5);
  }

  @Test
  void aScanUsesOnlyTheConfiguredNumberOfContainers() {
    BillOfMaterials ability = craft.ability(AbilitySlot.SECOND, 1, BillOfMaterials.class);
    ability.getConfig().maxContainers = 1;
    BlockRef near = chest(3, 0, new FakeItem(OAK, 1));
    BlockRef next = chest(6, 0, new FakeItem(STONE, 5));

    assertThat(payment().take(FakeItem.of("stone"))).isNull();
    assertThat(near.container().item(0).amount()).isEqualTo(1);
    assertThat(next.container().item(0).amount()).isEqualTo(5);
  }

  @Test
  void returnedBlocksGoBackToTheChestTheyWereDrawnFrom() {
    craft.ability(AbilitySlot.SECOND, 1, BillOfMaterials.class);
    BlockRef source = chest(6, 0, new FakeItem(STONE, 5));
    BlockRef nearer = chest(3, 0, new FakeItem(STONE, 1));
    ArchitectSupplyPayment payment = payment();
    payment.take(FakeItem.of("stone"));
    assertThat(nearer.container().item(0).amount()).isEqualTo(0);

    BillOfMaterials.sortBack(bench.player, List.of(new FakeItem(STONE, 1)));

    assertThat(nearer.container().item(0).amount()).isEqualTo(1);
    assertThat(source.container().item(0).amount()).isEqualTo(5);
  }

  @Test
  void returnedBlocksWithNoOriginGoToAChestAlreadyHoldingThem() {
    craft.ability(AbilitySlot.SECOND, 1, BillOfMaterials.class);
    BlockRef empty = chest(3, 0, new FakeItem(STONE, 1));
    BlockRef holding = chest(6, 0, new FakeItem(OAK, 4));

    BillOfMaterials.sortBack(bench.player, List.of(new FakeItem(OAK, 2)));

    assertThat(holding.container().item(0).amount()).isEqualTo(6);
    assertThat(empty.container().item(0).type()).isEqualTo(STONE);
    assertThat(bench.count(OAK)).isZero();
  }

  @Test
  void returnedBlocksNoChestHoldsLandInTheInventory() {
    craft.ability(AbilitySlot.SECOND, 1, BillOfMaterials.class);
    chest(3, 0, new FakeItem(STONE, 1));

    BillOfMaterials.sortBack(bench.player, List.of(new FakeItem(OAK, 2)));

    assertThat(bench.count(OAK)).isEqualTo(2);
  }

  @Test
  void blocksAnEraserHandedBackAreSortedIntoStorage() {
    BillOfMaterials ability = craft.ability(AbilitySlot.SECOND, 2, BillOfMaterials.class);
    BlockRef holding = chest(3, 0, new FakeItem(STONE, 4));
    Map<Id, Integer> before = new HashMap<>();
    bench.player.inventory().setItem(12, new FakeItem(STONE, 3));

    ability.settle(bench.player, before);

    assertThat(holding.container().item(0).amount()).isEqualTo(7);
    assertThat(bench.count(STONE)).isZero();
  }

  @Test
  void blocksCarriedBeforeTheEraseAreLeftAlone() {
    BillOfMaterials ability = craft.ability(AbilitySlot.SECOND, 2, BillOfMaterials.class);
    BlockRef holding = chest(3, 0, new FakeItem(STONE, 4));
    bench.player.inventory().setItem(12, new FakeItem(STONE, 3));

    ability.settle(bench.player, Map.of(STONE, 3));

    assertThat(holding.container().item(0).amount()).isEqualTo(4);
    assertThat(bench.count(STONE)).isEqualTo(3);
  }

  @Test
  void pullTakesStacksOutOfStorageAndStoredCountsThem() {
    craft.ability(AbilitySlot.SECOND, 1, BillOfMaterials.class);
    BlockRef chest = chest(3, 0, new FakeItem(STONE, 5));
    assertThat(BillOfMaterials.stored(bench.player, STONE)).isEqualTo(5);

    List<ItemRef> pulled = BillOfMaterials.pull(bench.player, STONE, 2);

    assertThat(pulled).hasSize(2);
    assertThat(chest.container().item(0).amount()).isEqualTo(3);
  }

  private ArchitectSupplyPayment payment() {
    return new ArchitectSupplyPayment(bench.player, null);
  }

  private BlockRef chest(int x, int z, ItemRef stack) {
    bench.world.set(x, Y, z, "chest");
    BlockRef chest = bench.world.blockAt(x, Y, z);
    chest.container().setItem(0, stack);
    return chest;
  }

  private void guide(int length) {
    bench.upgrade("architect", MasterBuilder.class, 3);
    bench.player.holding(ChalkWandItem.create(Mode.LINE));
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    assertThat(chalk).isNotNull();
    assertThat(chalk.setGuide(bench.player, Mode.LINE, List.of(new BlockPos(0, Y, 8), new BlockPos(length - 1, Y, 8))))
        .isTrue();
  }

  private void fill() {
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, BlockFace.UP, null, UseResult.DENY, UseResult.DEFAULT));
    bench.player.setSneaking(false);
    bench.advance(80);
  }

  private List<BlockRef> row(int length) {
    List<BlockRef> cells = new java.util.ArrayList<>();
    for (int x = 0; x < length; x++) {
      cells.add(bench.world.blockAt(x, Y, 8));
    }
    return cells;
  }

  private record DenyChestAt(int x) implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, @Nullable Loc location, @Nullable EntityRef victim, Id adaptation) {
      return location == null || location.blockX() != x;
    }
  }
}
