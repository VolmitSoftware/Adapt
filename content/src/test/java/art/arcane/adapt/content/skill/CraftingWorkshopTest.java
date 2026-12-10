package art.arcane.adapt.content.skill;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.platform.EngineRecipeView;
import art.arcane.adapt.engine.protection.ProtectionProbePort;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.event.inventory.ItemCraftedEvent;
import art.arcane.adapt.platform.event.player.PlayerRecipeBookClickEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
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

class CraftingWorkshopTest {
  private static final Id PLANKS = Id.minecraft("oak_planks");
  private static final Id STICK = Id.minecraft("stick");
  private static final Id STICKS = Id.adapt("workshop-test-sticks");
  private static final Id MILK = Id.minecraft("milk_bucket");
  private static final Id BUCKET = Id.minecraft("bucket");
  private static final Id SUGAR = Id.minecraft("sugar");
  private static final Id CAKE = Id.minecraft("cake");
  private static final Id DIRT = Id.minecraft("dirt");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    platform.recipes().serverRecipe(new EngineRecipeView(STICKS, RecipeView.Kind.SHAPELESS, List.of(), Map.of(),
        List.of(RecipeChoice.ofTypes(List.of(PLANKS)), RecipeChoice.ofTypes(List.of(PLANKS))), new FakeItem(STICK, 4)));
    platform.recipes().serverRecipe(new EngineRecipeView(CAKE, RecipeView.Kind.SHAPELESS, List.of(), Map.of(),
        List.of(RecipeChoice.ofTypes(List.of(MILK)), RecipeChoice.ofTypes(List.of(SUGAR))), new FakeItem(CAKE, 1)));
    player = platform.player("Joiner", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillCrafting.class));
    profile = adapt.join(player);
    adapt.awaitTicks(adapt.core().getAdaptServer().getSkillRegistry()::isRecipeRegistrationReady, 10_000L);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(ProtectionProbePort.class);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aClickMovesOnlyWhatTheInventoryLacksOutOfANearbyChest() {
    masterwork();
    player.inventory().setItem(0, new FakeItem(PLANKS, 1));
    InventoryRef chest = chest(3, 0, new FakeItem(PLANKS, 10));

    click(player, STICKS, false);

    assertThat(count(player.inventory(), PLANKS)).isEqualTo(2);
    assertThat(count(chest, PLANKS)).isEqualTo(9);
  }

  @Test
  void aClickTakesNothingWhenTheInventoryAlreadyHasEnough() {
    masterwork();
    player.inventory().setItem(0, new FakeItem(PLANKS, 2));
    InventoryRef chest = chest(3, 0, new FakeItem(PLANKS, 10));

    click(player, STICKS, false);

    assertThat(count(player.inventory(), PLANKS)).isEqualTo(2);
    assertThat(count(chest, PLANKS)).isEqualTo(10);
  }

  @Test
  void aShiftClickMovesOneFullStackOfCraftsAndNoMore() {
    masterwork();
    InventoryRef chest = chest(3, 0, new FakeItem(PLANKS, 64), new FakeItem(PLANKS, 64), new FakeItem(PLANKS, 64),
        new FakeItem(PLANKS, 8));

    click(player, STICKS, true);

    assertThat(count(player.inventory(), PLANKS)).isEqualTo(128);
    assertThat(count(chest, PLANKS)).isEqualTo(72);
  }

  @Test
  void theEnderChestAndACarriedBackpackAreSourcesToo() {
    masterwork();
    player.enderChest().setItem(4, new FakeItem(PLANKS, 1));
    ItemRef pack = BackpackItem.create(BackpackItem.Data.of("pack", BackpackItem.Mode.SLOTS, 9, 1));
    BackpackItem.writeContents(pack, new ItemRef[]{new FakeItem(PLANKS, 1)});
    player.inventory().setItem(8, pack);

    click(player, STICKS, false);

    assertThat(count(player.inventory(), PLANKS)).isEqualTo(2);
    assertThat(count(player.enderChest(), PLANKS)).isZero();
    assertThat(BackpackItem.readContents(player.inventory().item(8))).allMatch((ItemRef stored) -> stored == null);
  }

  @Test
  void aFullInventoryTakesNothingAndThePartlyFullOneOnlyWhatFits() {
    masterwork();
    for (int slot = 0; slot < 36; slot++) {
      player.inventory().setItem(slot, new FakeItem(DIRT, 64));
    }
    InventoryRef chest = chest(3, 0, new FakeItem(PLANKS, 64), new FakeItem(PLANKS, 64));

    click(player, STICKS, true);

    assertThat(count(chest, PLANKS)).isEqualTo(128);
    assertThat(count(player.inventory(), PLANKS)).isZero();

    player.inventory().clear(35);
    click(player, STICKS, true);

    assertThat(count(player.inventory(), PLANKS)).isEqualTo(64);
    assertThat(count(chest, PLANKS)).isEqualTo(64);
  }

  @Test
  void twoPlayersAtOneChestNeverShareAStack() {
    masterwork();
    FakePlayer other = platform.player("Carver", 1.5D, 61D, 0.5D);
    AdaptPlayer otherProfile = adapt.join(other);
    masterwork(otherProfile);
    InventoryRef chest = chest(3, 0, new FakeItem(PLANKS, 3));

    click(player, STICKS, false);
    click(other, STICKS, false);

    assertThat(count(player.inventory(), PLANKS)).isEqualTo(2);
    assertThat(count(other.inventory(), PLANKS)).isZero();
    assertThat(count(chest, PLANKS)).isEqualTo(1);
  }

  @Test
  void aMilkBucketMovesAsItselfAndNoBucketIsMade() {
    masterwork();
    ItemRef milk = new FakeItem(MILK, 1);
    milk.setMaxStackSize(1);
    player.inventory().setItem(0, new FakeItem(SUGAR, 1));
    InventoryRef chest = chest(3, 0, milk);

    click(player, CAKE, false);

    assertThat(count(player.inventory(), MILK)).isEqualTo(1);
    assertThat(count(chest, MILK)).isZero();
    assertThat(count(player.inventory(), BUCKET) + count(chest, BUCKET)).isZero();
  }

  @Test
  void shiftCraftsAndCancelledCraftsTakeNothingMore() {
    masterwork();
    InventoryRef chest = chest(3, 0, new FakeItem(PLANKS, 10));
    click(player, STICKS, false);
    List<ItemRef> matrix = List.of(new FakeItem(PLANKS, 1), new FakeItem(PLANKS, 1));

    CraftItemEvent cancelled = new CraftItemEvent(player, InventoryKind.WORKBENCH, 0, 0, ClickKind.SHIFT_LEFT,
        InventoryAction.MOVE_TO_OTHER_INVENTORY, -1, new FakeItem(STICK, 4), FakeItem.empty(), STICKS,
        CraftItemEvent.RecipeKind.SHAPELESS, matrix);
    cancelled.setCancelled(true);
    adapt.post(cancelled);
    adapt.post(new CraftItemEvent(player, InventoryKind.WORKBENCH, 0, 0, ClickKind.SHIFT_LEFT,
        InventoryAction.MOVE_TO_OTHER_INVENTORY, -1, new FakeItem(STICK, 4), FakeItem.empty(), STICKS,
        CraftItemEvent.RecipeKind.SHAPELESS, matrix));
    adapt.post(new ItemCraftedEvent(player, new FakeItem(STICK, 4), STICKS));
    platform.scheduler().advance(3);

    assertThat(count(player.inventory(), PLANKS)).isEqualTo(2);
    assertThat(count(chest, PLANKS)).isEqualTo(8);
    assertThat(count(player.inventory(), STICK)).isZero();
  }

  @Test
  void aChestTheProtectionCheckRefusesIsNeverTouched() {
    masterwork();
    InventoryRef chest = chest(3, 0, new FakeItem(PLANKS, 10));
    AdaptPorts.install(ProtectionProbePort.class, new ProtectionProbePort() {
      @Override
      public boolean probeUse(PlayerRef actor, BlockRef target) {
        return !(target.x() == 3 && target.z() == 0);
      }
    });

    click(player, STICKS, false);

    assertThat(count(chest, PLANKS)).isEqualTo(10);
    assertThat(count(player.inventory(), PLANKS)).isZero();
  }

  @Test
  void chestsInUnloadedChunksOrOutOfRangeAreNeverTouched() {
    masterwork();
    InventoryRef unloaded = chest(-3, 0, new FakeItem(PLANKS, 10));
    platform.world().unloadChunk(-1, 0);
    InventoryRef far = chest(10, 0, new FakeItem(PLANKS, 10));

    click(player, STICKS, false);

    assertThat(count(unloaded, PLANKS)).isEqualTo(10);
    assertThat(count(far, PLANKS)).isEqualTo(10);
    assertThat(count(player.inventory(), PLANKS)).isZero();
  }

  @Test
  void withoutTheMasterworkOrOutsideATableNothingMoves() {
    InventoryRef chest = chest(3, 0, new FakeItem(PLANKS, 10));
    click(player, STICKS, false);
    assertThat(count(chest, PLANKS)).isEqualTo(10);

    masterwork();
    adapt.post(new InventoryCloseEvent(player, InventoryKind.WORKBENCH));
    adapt.post(new PlayerRecipeBookClickEvent(player, STICKS, false));

    assertThat(count(chest, PLANKS)).isEqualTo(10);
    assertThat(count(player.inventory(), PLANKS)).isZero();
  }

  @Test
  void theNearestChestIsDrainedFirst() {
    masterwork();
    player.inventory().setItem(0, new FakeItem(PLANKS, 1));
    InventoryRef near = chest(2, 0, new FakeItem(PLANKS, 10));
    InventoryRef far = chest(6, 0, new FakeItem(PLANKS, 10));

    click(player, STICKS, false);

    assertThat(count(player.inventory(), PLANKS)).isEqualTo(2);
    assertThat(count(near, PLANKS)).isEqualTo(9);
    assertThat(count(far, PLANKS)).isEqualTo(10);
  }

  @Test
  void aClickBringsOneCraftMoreThanTheGridAlreadyHolds() {
    masterwork();
    InventoryRef chest = chest(3, 0, new FakeItem(PLANKS, 10));
    FakeContainer table = new FakeContainer(10);
    table.setItem(1, new FakeItem(PLANKS, 1));
    table.setItem(2, new FakeItem(PLANKS, 1));

    click(player, table, STICKS, false);

    assertThat(count(player.inventory(), PLANKS)).isEqualTo(2);
    assertThat(count(chest, PLANKS)).isEqualTo(8);
  }

  private InventoryRef chest(int x, int z, ItemRef... stacks) {
    platform.world().set(x, 61, z, "chest");
    InventoryRef chest = platform.world().blockAt(x, 61, z).container();
    for (int slot = 0; slot < stacks.length; slot++) {
      chest.setItem(slot, stacks[slot]);
    }
    return chest;
  }

  private void click(FakePlayer who, Id recipe, boolean makeAll) {
    click(who, new FakeContainer(10), recipe, makeAll);
  }

  private void click(FakePlayer who, FakeContainer table, Id recipe, boolean makeAll) {
    who.openMenu(table, new Loc(platform.world(), 0, 61, 1));
    adapt.post(new InventoryOpenEvent(who, InventoryKind.WORKBENCH, table, null, null));
    adapt.post(new PlayerRecipeBookClickEvent(who, recipe, makeAll));
  }

  private static int count(InventoryRef inventory, Id type) {
    int total = 0;
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef item = inventory.item(slot);
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        total += item.amount();
      }
    }
    return total;
  }

  private void masterwork() {
    masterwork(profile);
  }

  private static void masterwork(AdaptPlayer who) {
    PlayerSkillLine line = who.getData().getSkillLine("crafting");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(who.getData(),
        AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("crafting"))).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
