package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.engine.platform.EngineRecipeView;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerRecipeBookClickEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static art.arcane.adapt.content.mutation.signature.SignatureBench.Y;
import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Crafting, third ability: a crafting table in a room you built makes its chests your workshop. */
class WorkshopWallsTest {
  private static final Id PLANKS = Id.minecraft("oak_planks");
  private static final Id STICK = Id.minecraft("stick");
  private static final Id STONE_BRICKS = Id.minecraft("stone_bricks");
  private static final Id STICKS_RECIPE = Id.minecraft("sticks_test");

  @TempDir
  Path data;

  private ArchitectRig rig;
  private OwnedWorld owned;
  private WorkshopWalls walls;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "crafting", SkillCrafting.class);
    owned = new OwnedWorld();
    rig.bench.platform.recipes().serverRecipe(new EngineRecipeView(STICKS_RECIPE, RecipeView.Kind.SHAPELESS, List.of(), Map.of(),
        List.of(RecipeChoice.ofTypes(List.of(PLANKS)), RecipeChoice.ofTypes(List.of(PLANKS))), new FakeItem(STICK, 4)));
    for (int x = 9; x <= 13; x++) {
      for (int y = Y - 1; y <= Y + 2; y++) {
        for (int z = 9; z <= 13; z++) {
          boolean inside = x >= 10 && x <= 12 && y >= Y && y <= Y + 1 && z >= 10 && z <= 12;
          if (!inside) {
            rig.bench.world.set(new BlockPos(x, y, z), FakeBlockState.of("stone"));
            owned.own(rig.bench.world.blockAt(x, y, z), rig.bench.player);
          }
        }
      }
    }
  }

  @AfterEach
  void stop() {
    owned.close();
    rig.close();
  }

  private void workshop(int level) {
    walls = rig.learn(AbilitySlot.THIRD, level, WorkshopWalls.class);
    walls.getConfig().scanMillis = 0L;
    rig.place(11, Y, 11, "crafting_table");
    rig.bench.advance(40);
  }

  private InventoryRef chest(int x, int z, PlayerRef placer, ItemRef... stored) {
    BlockRef block = rig.block(x, Y, z, "chest");
    owned.own(block, placer);
    for (ItemRef item : stored) {
      block.container().addItem(item);
    }
    return block.container();
  }

  private void click() {
    rig.bench.adapt.post(new PlayerRecipeBookClickEvent(rig.bench.player, STICKS_RECIPE, false));
  }

  private static int count(InventoryRef inventory, Id type) {
    int total = 0;
    for (ItemRef item : inventory.contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        total += item.amount();
      }
    }
    return total;
  }

  private void goTo(double x) {
    rig.bench.player.moveTo(new Loc(rig.bench.world, x, Y, 0.5D));
  }

  @Test
  void aRecipeBookCraftPullsFromOwnedContainersInTheWorkshop() {
    workshop(1);
    InventoryRef store = chest(10, 10, rig.bench.player, new FakeItem(PLANKS, 10));

    click();

    assertThat(count(rig.bench.player.inventory(), PLANKS)).isEqualTo(2);
    assertThat(count(store, PLANKS)).isEqualTo(8);
  }

  @Test
  void aBuildToolPaysFromWorkshopContainersAfterTheInventory() {
    workshop(1);
    InventoryRef store = chest(10, 10, rig.bench.player, new FakeItem(STONE_BRICKS, 5));
    rig.bench.player.inventory().setItem(0, new FakeItem(STONE_BRICKS, 1));
    ArchitectSupplyPayment payment = new ArchitectSupplyPayment(rig.bench.player, null);

    ItemRef first = payment.take(FakeItem.of("stone_bricks"));
    ItemRef second = payment.take(FakeItem.of("stone_bricks"));

    assertThat(first).isNotNull();
    assertThat(second).isNotNull();
    assertThat(count(rig.bench.player.inventory(), STONE_BRICKS)).isZero();
    assertThat(count(store, STONE_BRICKS)).isEqualTo(4);
    payment.giveBack(second);
    assertThat(count(store, STONE_BRICKS)).isEqualTo(5);
  }

  @Test
  void anotherPlayersChestInsideTheWallsIsNeverPulled() {
    workshop(1);
    FakePlayer stranger = rig.bench.platform.player("Stranger", 20.5D, Y, 20.5D);
    InventoryRef theirs = chest(12, 12, stranger, new FakeItem(PLANKS, 10));

    click();
    ItemRef paid = new ArchitectSupplyPayment(rig.bench.player, null).take(FakeItem.of("oak_planks"));

    assertThat(count(rig.bench.player.inventory(), PLANKS)).isZero();
    assertThat(paid).isNull();
    assertThat(count(theirs, PLANKS)).isEqualTo(10);
  }

  @Test
  void anUnloadedWorkshopIsSkippedAndNeverLoaded() {
    workshop(1);
    InventoryRef store = chest(10, 10, rig.bench.player, new FakeItem(PLANKS, 10));
    rig.bench.world.unloadChunk(0, 0);

    click();

    assertThat(count(rig.bench.player.inventory(), PLANKS)).isZero();
    assertThat(count(store, PLANKS)).isEqualTo(10);
    assertThat(rig.bench.world.isChunkLoaded(0, 0)).isFalse();
  }

  @Test
  void aWorkshopReachesFarEnoughForItsLevelAndLevelThreeAnywhereInTheWorld() {
    workshop(1);
    InventoryRef store = chest(10, 10, rig.bench.player, new FakeItem(PLANKS, 64));

    goTo(100.5D);
    click();
    assertThat(count(rig.bench.player.inventory(), PLANKS)).as("past the level 1 range of 64").isZero();

    rig.bench.kit.learn("architect", "crafting", AbilitySlot.THIRD, 2);
    rig.bench.advance(2);
    click();
    assertThat(count(rig.bench.player.inventory(), PLANKS)).as("inside the level 2 range of 256").isEqualTo(2);

    goTo(1000.5D);
    click();
    assertThat(count(rig.bench.player.inventory(), PLANKS)).as("past the level 2 range").isEqualTo(2);

    for (int slot = 0; slot < rig.bench.player.inventory().size(); slot++) {
      rig.bench.player.inventory().clear(slot);
    }
    rig.bench.kit.learn("architect", "crafting", AbilitySlot.THIRD, 3);
    rig.bench.advance(2);
    click();
    assertThat(count(rig.bench.player.inventory(), PLANKS)).as("level 3 reaches anywhere").isEqualTo(2);
    assertThat(count(store, PLANKS)).isEqualTo(60);
  }

  @Test
  void itemsAreMovedNeverCopied() {
    workshop(1);
    InventoryRef store = chest(10, 10, rig.bench.player, new FakeItem(PLANKS, 12));
    InventoryRef second = chest(12, 10, rig.bench.player, new FakeItem(PLANKS, 12));

    click();
    click();

    assertThat(count(rig.bench.player.inventory(), PLANKS) + count(store, PLANKS) + count(second, PLANKS)).isEqualTo(24);
  }

  @Test
  void aRoomYouDidNotBuildIsNotAWorkshop() {
    walls = rig.learn(AbilitySlot.THIRD, 1, WorkshopWalls.class);
    FakePlayer stranger = rig.bench.platform.player("Stranger", 20.5D, Y, 20.5D);
    for (int x = 9; x <= 13; x++) {
      for (int y = Y - 1; y <= Y + 2; y++) {
        for (int z = 9; z <= 13; z++) {
          BlockRef block = rig.bench.world.blockAt(x, y, z);
          if (!block.isAir()) {
            owned.own(block, stranger);
          }
        }
      }
    }
    InventoryRef store = chest(10, 10, rig.bench.player, new FakeItem(PLANKS, 10));
    rig.place(11, Y, 11, "crafting_table");
    rig.bench.advance(40);

    click();

    assertThat(count(rig.bench.player.inventory(), PLANKS)).isZero();
    assertThat(count(store, PLANKS)).isEqualTo(10);
  }
}
