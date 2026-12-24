package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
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

class AxeRuntimeTest {
  private static final Id OAK_LOG = Id.minecraft("oak_log");

  @TempDir
  Path data;

  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Lumberjack", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillAxes.class));
    profile = adapt.join(player);
    for (Adaptation<?> adaptation : adapt.core().getAdaptServer().getSkillRegistry().getSkill("axes").getAdaptations()) {
      if (adaptation instanceof AxeChop || adaptation instanceof AxeCraftLogSwap) {
        profile.getData().getSkillLine("axes").setAdaptation(adaptation, 1);
      }
    }
    for (int y = 61; y <= 64; y++) {
      world.set(3, y, 3, "oak_log");
    }
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void switchingToAnAxeOfAnotherMaterialDoesNotSkipTheChopCooldown() {
    player.setSneaking(true);
    BlockRef base = world.blockAt(3, 61, 3);
    player.holding(FakeItem.tool("iron_axe", 250));
    chop(base);
    assertThat(world.blockAt(3, 64, 3).isAir()).isTrue();

    player.holding(FakeItem.tool("diamond_axe", 1561));
    chop(base);

    assertThat(world.blockAt(3, 63, 3).type()).isEqualTo(OAK_LOG);
  }

  @Test
  void aPlainClickOnALogLeavesItToStrippingByDefault() {
    player.holding(FakeItem.tool("iron_axe", 250));

    PlayerInteractEvent click = chop(world.blockAt(3, 61, 3));

    assertThat(click.isCancelled()).isFalse();
    assertThat(world.blockAt(3, 64, 3).type()).isEqualTo(OAK_LOG);
  }

  @Test
  void aSneakingClickChopsByDefault() {
    player.holding(FakeItem.tool("iron_axe", 250));
    player.setSneaking(true);

    PlayerInteractEvent click = chop(world.blockAt(3, 61, 3));

    assertThat(click.isCancelled()).isTrue();
    assertThat(world.blockAt(3, 64, 3).isAir()).isTrue();
  }

  @Test
  void aClickOnACreatureLeavesTheTreeBehindItStanding() {
    for (int y = 61; y <= 64; y++) {
      world.set(0, y, 2, "oak_log");
    }
    player.holding(FakeItem.tool("iron_axe", 250));
    player.setSneaking(true);

    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, player.inventory().mainHand(),
        world.blockAt(0, 62, 2), BlockFace.NORTH, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(world.blockAt(0, 64, 2).type()).isEqualTo(OAK_LOG);
  }

  @Test
  void logSwapCountsOnlyClicksThatTakeTheResult() {
    ItemRef result = FakeItem.of("oak_log").copyWithAmount(8);

    craft(InventoryAction.NOTHING, result, FakeItem.of("stone"));
    craft(InventoryAction.PICKUP_ALL, result, FakeItem.of("stone"));
    assertThat(profile.getData().getStat("axe.log-swap.conversions")).isZero();

    craft(InventoryAction.PICKUP_ALL, result, FakeItem.empty());
    assertThat(profile.getData().getStat("axe.log-swap.conversions")).isEqualTo(1D);
  }

  private void craft(InventoryAction action, ItemRef result, ItemRef cursor) {
    adapt.post(new CraftItemEvent(player, InventoryKind.CRAFTING, 0, 0, ClickKind.LEFT, action, -1, result, cursor,
        Id.adapt("axe-swapbirchoak"), CraftItemEvent.RecipeKind.SHAPELESS, List.of()));
  }

  private PlayerInteractEvent chop(BlockRef block) {
    return adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, player.inventory().mainHand(),
        block, BlockFace.NORTH, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
