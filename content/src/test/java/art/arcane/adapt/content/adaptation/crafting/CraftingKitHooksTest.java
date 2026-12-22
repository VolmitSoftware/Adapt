package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.engine.platform.EngineRecipeView;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeInventory;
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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Workshop's container pulls, extra recipe sources and held-item escrows. */
class CraftingKitHooksTest {
  private static final Id PLANKS = Id.minecraft("oak_planks");
  private static final Id STICK = Id.minecraft("stick");
  private static final Id IRON = Id.minecraft("iron_ingot");
  private static final RecipeView STICKS = new EngineRecipeView(STICK, RecipeView.Kind.SHAPED, List.of("P", "P"),
      Map.of('P', RecipeChoice.ofTypes(List.of(PLANKS))), List.of(), new FakeItem(STICK, 4));

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Smith", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillCrafting.class));
    adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void pullFromMovesOneCraftFromTheGivenContainer() {
    FakeWorld world = platform.world();
    world.set(3, 61, 0, "chest");
    BlockRef chest = world.blockAt(3, 61, 0);
    chest.container().setItem(0, new FakeItem(PLANKS, 5));

    List<Workshop.Move> moves = Workshop.pullFrom(player, STICKS, false, List.of(chest, chest));

    assertThat(moves).isNotEmpty();
    assertThat(player.inventory().contains(PLANKS, 2)).isTrue();
    assertThat(chest.container().item(0).amount()).isEqualTo(3);
  }

  @Test
  void pullFromSkipsAContainerAnotherPlayerHasOpen() {
    FakeWorld world = platform.world();
    world.set(3, 61, 0, "chest");
    BlockRef chest = world.blockAt(3, 61, 0);
    chest.container().setItem(0, new FakeItem(PLANKS, 5));
    FakePlayer other = platform.player("Looker", 2.5D, 61D, 0.5D);
    adapt.join(other);
    other.openContainer(chest);

    List<Workshop.Move> moves = Workshop.pullFrom(player, STICKS, false, List.of(chest));

    assertThat(moves).isEmpty();
    assertThat(chest.container().item(0).amount()).isEqualTo(5);
  }

  @Test
  void containersListsOpenableChestsInRangeOnly() {
    FakeWorld world = platform.world();
    world.set(3, 61, 0, "chest");
    world.set(40, 61, 0, "chest");
    BlockRef near = world.blockAt(3, 61, 0);

    List<Workshop.Source> sources = Workshop.containers(player, 8D, null);

    assertThat(Workshop.mayOpen(player, List.of(near), null)).isTrue();
    assertThat(sources).singleElement().satisfies((Workshop.Source source) ->
        assertThat(source.at()).isEqualTo(near.center()));
    assertThat(Workshop.containers(player, 0D, null)).isEmpty();
  }

  @Test
  void aRecipeSourceSuppliesARecipeBookFill() {
    FakeInventory satchel = new FakeInventory();
    satchel.setItem(0, new FakeItem(PLANKS, 4));
    Subscription source = CraftingRecipeSources.add("satchel", (PlayerRef p) -> satchel);
    try {
      List<Workshop.Move> moves = Workshop.supply(player, STICKS, false, 0D, null);

      assertThat(moves).isNotEmpty();
      assertThat(player.inventory().contains(PLANKS, 2)).isTrue();
    } finally {
      source.cancel();
    }
    assertThat(CraftingRecipeSources.inventories(player)).isEmpty();
  }

  @Test
  void anEscrowHandsBackWhatItHeldMinusWhatCrumbled() {
    player.inventory().setItem(0, new FakeItem(IRON, 5));

    HeldItems.Escrow escrow = HeldItems.take(player, List.of(new FakeItem(IRON, 3)), Id.adapt("ring"));

    assertThat(player.inventory().contains(IRON, 3)).isFalse();
    assertThat(escrow.items()).singleElement().satisfies((ItemRef item) -> assertThat(item.amount()).isEqualTo(3));
    assertThat(escrow.crumble(new FakeItem(IRON, 1), 1)).isEqualTo(1);
    escrow.giveBack();
    escrow.giveBack();
    assertThat(player.inventory().contains(IRON, 4)).isTrue();
    assertThat(player.inventory().contains(IRON, 5)).isFalse();
    assertThat(escrow.source()).isEqualTo(Id.adapt("ring"));
  }

  @Test
  void heldItemsComeBackOnQuitAndAfterACrash() {
    player.inventory().setItem(0, new FakeItem(IRON, 2));
    HeldItems.take(player, List.of(new FakeItem(IRON, 2)), Id.adapt("ring"));
    HeldItems.Listener listener = new HeldItems.Listener();

    listener.on(new PlayerQuitEvent(player));
    assertThat(player.inventory().contains(IRON, 2)).isTrue();

    player.data().set(DataKey.adapt("held_items", DataCodecs.BYTE_ARRAY),
        platform.host().items().serializeItems(List.of(new FakeItem(STICK, 3))));
    listener.on(new PlayerJoinEvent(player));
    listener.on(new PlayerJoinEvent(player));
    assertThat(player.inventory().contains(STICK, 3)).isTrue();
    assertThat(player.inventory().contains(STICK, 4)).isFalse();
  }
}
