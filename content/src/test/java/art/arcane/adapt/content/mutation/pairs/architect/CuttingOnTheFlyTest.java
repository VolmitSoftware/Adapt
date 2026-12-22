package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.signature.CuttingOnTheFly;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.engine.value.MaterialCount;
import art.arcane.adapt.engine.value.MaterialRecipe;
import art.arcane.adapt.engine.value.MaterialValuePort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static art.arcane.adapt.content.mutation.signature.SignatureBench.Y;
import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Crafting, first ability: builds and placements short of a shape cut it from carried base blocks. */
class CuttingOnTheFlyTest {
  private static final Id STAIRS = Id.minecraft("stone_brick_stairs");
  private static final Id BRICKS = Id.minecraft("stone_bricks");
  private static final Id STONE = Id.minecraft("stone");
  private static final Id COBBLESTONE = Id.minecraft("cobblestone");

  @TempDir
  Path data;

  private ArchitectRig rig;
  private OwnedWorld owned;
  private final Map<Id, List<MaterialRecipe>> byOutput = new HashMap<>();

  @BeforeEach
  void start() {
    byOutput.put(STAIRS, List.of(recipe(BRICKS, 6, STAIRS, 4, MaterialRecipe.Kind.CRAFTING),
        recipe(BRICKS, 1, STAIRS, 1, MaterialRecipe.Kind.STONECUTTING)));
    byOutput.put(STONE, List.of(recipe(COBBLESTONE, 1, STONE, 1, MaterialRecipe.Kind.OTHER)));
    AdaptPorts.install(MaterialValuePort.class, new Recipes(byOutput));
    rig = new ArchitectRig(data, "crafting", SkillCrafting.class);
    owned = new OwnedWorld();
  }

  @AfterEach
  void stop() {
    owned.close();
    rig.close();
    AdaptPorts.uninstall(MaterialValuePort.class);
  }

  private void relearn(int level) {
    rig.bench.kit.learn("architect", "crafting", AbilitySlot.FIRST, level);
  }

  private CuttingOnTheFly learn(int level) {
    CuttingOnTheFly cutting = rig.learn(AbilitySlot.FIRST, level, CuttingOnTheFly.class);
    setConfig(cutting, "scanMillis", 0L);
    return cutting;
  }

  private ItemRef pay() {
    return new ArchitectSupplyPayment(rig.bench.player, null).take(FakeItem.of("stone_brick_stairs"));
  }

  private int carried(Id type) {
    int total = 0;
    for (ItemRef item : rig.bench.player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        total += item.amount();
      }
    }
    return total;
  }

  private InventoryRef chest(int x, int z, ItemRef stored) {
    BlockRef block = rig.block(x, Y, z, "chest");
    owned.own(block, rig.bench.player);
    block.container().addItem(stored);
    return block.container();
  }

  @Test
  void aHandThatRunsOutOfAStackIsCutAFreshOneFromBaseBlocks() {
    learn(1);
    rig.bench.player.inventory().setItem(20, new FakeItem(BRICKS, 20));

    ItemRef hand = shortCut(FakeItem.of("stone_brick_stairs"));

    assertThat(hand).isNotNull();
    assertThat(hand.type()).isEqualTo(STAIRS);
    assertThat(hand.amount()).isEqualTo(16);
    assertThat(carried(BRICKS)).isEqualTo(4);
  }

  /** What the Supply Line asks the registered cutters for when a hand refill finds no matching stack. */
  private ItemRef shortCut(ItemRef template) {
    try {
      java.lang.reflect.Method ask = ArchitectSupplyLine.class.getDeclaredMethod("cutShort", PlayerRef.class, ItemRef.class);
      ask.setAccessible(true);
      return (ItemRef) ask.invoke(null, rig.bench.player, template);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  @Test
  void aBuildPaymentCutsTheShapeItNeedsAtTheStonecuttersYield() {
    learn(1);
    rig.bench.player.inventory().setItem(20, new FakeItem(BRICKS, 20));

    ItemRef stair = pay();

    assertThat(stair).isNotNull();
    assertThat(stair.type()).isEqualTo(STAIRS);
    assertThat(stair.amount()).isEqualTo(1);
    assertThat(carried(BRICKS)).isEqualTo(19);
  }

  @Test
  void aChalkFillShortOfStairsCutsThemFromStoneBricks() {
    learn(1);
    rig.bench.upgrade("architect", MasterBuilder.class, 1);
    ItemRef wand = ChalkWandItem.create(ChalkWandItem.Mode.LINE);
    ChalkWandItem.writePlan(wand, new ChalkWandItem.Plan(rig.bench.world.uid(),
        List.of(new ChalkWandItem.Point(2, Y, 3), new ChalkWandItem.Point(9, Y, 3)), ChalkWandItem.Plane.XZ));
    rig.bench.player.holding(wand);
    rig.bench.player.setSneaking(true);
    rig.bench.player.inventory().setOffHand(new FakeItem(STAIRS, 1));
    rig.bench.player.inventory().setItem(20, new FakeItem(BRICKS, 20));

    rig.bench.adapt.post(new PlayerInteractEvent(rig.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        rig.bench.player.inventory().mainHand(), null, BlockFace.UP, null, UseResult.DENY, UseResult.DEFAULT));
    rig.bench.advance(20);

    List<BlockRef> row = new ArrayList<>();
    for (int x = 2; x <= 9; x++) {
      row.add(rig.bench.world.blockAt(x, Y, 3));
    }
    assertThat(rig.bench.placed(STAIRS, row)).isEqualTo(8);
    assertThat(20 - carried(BRICKS)).isGreaterThanOrEqualTo(7);
  }

  @Test
  void aCraftingRecipeKeepsTheSurplusPiecesInTheInventoryForTheNextBlock() {
    byOutput.put(STAIRS, List.of(recipe(BRICKS, 6, STAIRS, 4, MaterialRecipe.Kind.CRAFTING)));
    learn(1);
    rig.bench.player.inventory().setItem(20, new FakeItem(BRICKS, 12));

    for (int block = 0; block < 4; block++) {
      assertThat(pay()).isNotNull();
    }
    assertThat(carried(BRICKS)).isEqualTo(6);
    assertThat(carried(STAIRS)).isZero();

    assertThat(pay()).isNotNull();
    assertThat(carried(BRICKS)).isZero();
    assertThat(carried(STAIRS)).isEqualTo(3);
  }

  @Test
  void placedContainersAreOnlyReadFromLevelThree() {
    InventoryRef store = chest(4, 4, new FakeItem(BRICKS, 10));

    learn(2);
    assertThat(pay()).isNull();
    assertThat(store.item(0).amount()).isEqualTo(10);

    relearn(3);
    ItemRef stair = pay();

    assertThat(stair).isNotNull();
    assertThat(stair.type()).isEqualTo(STAIRS);
    assertThat(store.item(0).amount()).isEqualTo(9);
  }

  @Test
  void aContainerPastTheRangeIsNotRead() {
    InventoryRef store = chest(4, 4, new FakeItem(BRICKS, 10));
    CuttingOnTheFly cutting = learn(3);
    setConfig(cutting, "placedRange", 3D);

    assertThat(pay()).isNull();
    assertThat(store.item(0).amount()).isEqualTo(10);
  }

  @Test
  void aContainerThePlayerMayNotOpenIsSkipped() {
    InventoryRef store = chest(4, 4, new FakeItem(BRICKS, 10));
    learn(3);
    Protector claim = new Protector() {
      @Override
      public String name() {
        return "claim";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
        return check != ProtectionCheck.ACCESS_CHEST;
      }
    };
    AdaptApi.protection().register(claim);
    try {
      assertThat(pay()).isNull();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(store.item(0).amount()).isEqualTo(10);
  }

  @Test
  void aFurnaceRecipeIsNeverUsedToCut() {
    learn(3);
    rig.bench.player.inventory().setItem(20, new FakeItem(COBBLESTONE, 20));

    ItemRef stone = new ArchitectSupplyPayment(rig.bench.player, null).take(FakeItem.of("stone"));

    assertThat(stone).isNull();
    assertThat(carried(COBBLESTONE)).isEqualTo(20);
  }

  @Test
  void aPlayerWithoutTheAbilityCutsNothing() {
    rig.bench.kit.mutate("architect", "crafting");
    rig.bench.player.inventory().setItem(20, new FakeItem(BRICKS, 20));

    assertThat(pay()).isNull();
    assertThat(carried(BRICKS)).isEqualTo(20);
  }

  private static MaterialRecipe recipe(Id input, int inputs, Id output, int outputs, MaterialRecipe.Kind kind) {
    return new MaterialRecipe(new ArrayList<>(List.of(new MaterialCount(input, inputs))), new MaterialCount(output, outputs),
        kind);
  }

  private record Recipes(Map<Id, List<MaterialRecipe>> byOutput) implements MaterialValuePort {
    @Override
    public List<MaterialRecipe> recipesFor(Id material) {
      return byOutput.getOrDefault(material, List.of());
    }

    @Override
    public boolean breaksInstantly(Id material) {
      return false;
    }
  }

  private void setConfig(CuttingOnTheFly cutting, String field, Object value) {
    try {
      Object config = cutting.getConfig();
      java.lang.reflect.Field f = config.getClass().getDeclaredField(field);
      f.setAccessible(true);
      f.set(config, value);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }
}
