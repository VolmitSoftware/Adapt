package art.arcane.adapt.content.adaptation.crafting.upgraded;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.crafting.CraftingBulkArtisan;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.adaptation.crafting.CraftingStations;
import art.arcane.adapt.content.adaptation.crafting.LedgerWorkbench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.platform.EngineRecipeView;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareResultEvent;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** The hooks Grand Artisan, Unmaker and the Artisan's Ledger expose to pair abilities. */
class CraftingUpgradeHooksTest {
  private static final Id DIAMOND = Id.minecraft("diamond");
  private static final Id IRON_INGOT = Id.minecraft("iron_ingot");
  private static final Id PICKAXE = Id.minecraft("diamond_pickaxe");
  private static final Id PLANKS = Id.minecraft("oak_planks");
  private static final Id STICK = Id.minecraft("stick");
  private static final Id BAMBOO = Id.minecraft("bamboo");
  private static final Id TEST = Id.adapt("hooks-test");

  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;
  private FakeInventory table;
  private final List<Subscription> subscriptions = new ArrayList<>();

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    platform.recipes().serverRecipe(new EngineRecipeView(STICK, RecipeView.Kind.SHAPED, List.of("P", "P"),
        Map.of('P', RecipeChoice.ofTypes(List.of(PLANKS))), List.of(), new FakeItem(STICK, 4)));
    player = platform.player("Smith", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillCrafting.class, SkillArchitect.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
    table = new FakeInventory();
    player.openMenu(table, player.location());
    player.setLevel(30);
    mutate();
  }

  @AfterEach
  void stop() {
    for (Subscription subscription : subscriptions) {
      subscription.cancel();
    }
    GrandArtisan.addTemplate(TEST, (PlayerRef p, ItemRef template, ItemRef base, ItemRef addition) -> null);
    Unmaker.yieldWhen(TEST, (PlayerRef p) -> false);
    CraftingStations.contributeResult(TEST, (PlayerRef p, ItemRef item) -> item);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aReforgeBranchAnswersItsOwnAdditionAtTheReforgePrice() {
    learn(GrandArtisan.class, 1);
    subscriptions.add(GrandArtisan.addReforgeBranch((PlayerRef p, ItemRef base, ItemRef addition) ->
        addition.type().equals(IRON_INGOT) ? marked(base, "branched") : null));
    load(FakeItem.empty(), FakeItem.tool("diamond_pickaxe", 1561), new FakeItem(IRON_INGOT, 2));

    assertThat(prepare().result()).isNotNull();
    assertThat(take().isCancelled()).isTrue();

    assertThat(taken().lore()).contains("branched");
    assertThat(player.level()).isEqualTo(25);
    assertThat(table.item(2).amount()).isEqualTo(1);
  }

  @Test
  void aTemplateHandlerAnswersItsTemplateAndUsesOneUp() {
    learn(GrandArtisan.class, 1);
    GrandArtisan.addTemplate(TEST, (PlayerRef p, ItemRef template, ItemRef base, ItemRef addition) ->
        template.type().equals(Id.minecraft("paper")) ? marked(base, "templated") : null);
    load(new FakeItem(Id.minecraft("paper"), 2), FakeItem.tool("diamond_pickaxe", 1561), new FakeItem(DIAMOND, 1));

    prepare();
    take();

    assertThat(taken().lore()).contains("templated");
    assertThat(table.item(0).amount()).isEqualTo(1);
  }

  @Test
  void aRollKindReplacesARollAndBiasesAndListenersHearTheTake() {
    learn(GrandArtisan.class, 1);
    AtomicInteger leaned = new AtomicInteger();
    List<ItemRef> heard = new ArrayList<>();
    subscriptions.add(GrandArtisan.reforgeBias(new GrandArtisan.ReforgeBias() {
      @Override
      public @Nullable CraftingMasterwork.Bias bias(PlayerRef p, ItemRef gear, ItemRef extra) {
        return new CraftingMasterwork.Bias(1D, false);
      }

      @Override
      public void reforged(PlayerRef p, ItemRef extra) {
        leaned.incrementAndGet();
      }
    }));
    subscriptions.add(GrandArtisan.registerRoll(new GrandArtisan.RollKind() {
      @Override
      public boolean offered(PlayerRef reforger, ItemRef gear) {
        return true;
      }

      @Override
      public ItemRef apply(ItemRef gear) {
        return marked(gear, "rolled");
      }
    }));
    subscriptions.add(GrandArtisan.onReforge((PlayerRef p, ItemRef item) -> heard.add(item)));
    load(FakeItem.empty(), FakeItem.tool("diamond_pickaxe", 1561), new FakeItem(DIAMOND, 1));

    prepare();
    take();

    assertThat(taken().lore()).contains("rolled");
    assertThat(leaned).hasValue(1);
    assertThat(heard).singleElement().satisfies((ItemRef item) -> assertThat(item.lore()).contains("rolled"));
  }

  @Test
  void unmakerYieldsTheGestureToAClaimAndRunsPassesBeforeCompacting() {
    learn(Unmaker.class, 1);
    player.setSneaking(true);
    player.inventory().setItem(3, new FakeItem(IRON_INGOT, 64));
    List<InventoryRef> passes = new ArrayList<>();
    subscriptions.add(Unmaker.beforeCompact((PlayerRef p, InventoryRef inventory) -> passes.add(inventory)));

    Unmaker.yieldWhen(TEST, (PlayerRef p) -> true);
    PlayerSwapHandItemsEvent yielded = swap();
    Unmaker.yieldWhen(TEST, (PlayerRef p) -> false);
    PlayerSwapHandItemsEvent compacted = swap();

    assertThat(yielded.isCancelled()).isFalse();
    assertThat(compacted.isCancelled()).isTrue();
    assertThat(passes).hasSize(1);
  }

  @Test
  void aCarriedLedgerCraftsARecipeThroughTheResultHooks() {
    learn(FieldWorkshop.class, 1);
    List<ItemRef> bonus = new ArrayList<>();
    subscriptions.add(ArtisansLedger.onResult((PlayerRef p, Id result, ItemRef made) -> marked(made, "ledger")));
    subscriptions.add(CraftingBulkArtisan.onBonusCraft((PlayerRef p, ItemRef made) -> bonus.add(made)));
    CraftingStations.contributeResult(TEST, (PlayerRef p, ItemRef made) -> marked(made, "stamped"));

    assertThat(ArtisansLedger.craft(player, STICK, 1)).as("no ledger carried").isFalse();
    player.inventory().setItem(8, ArtisansLedger.ITEM.create(new ArtisansLedger.Data()));
    player.inventory().setItem(0, new FakeItem(PLANKS, 2));

    assertThat(ArtisansLedger.craft(player, STICK, 2)).as("materials for one craft only").isFalse();
    assertThat(player.inventory().contains(PLANKS, 2)).isTrue();
    assertThat(ArtisansLedger.craft(player, STICK, 1)).isTrue();

    int slot = player.inventory().first(STICK);
    assertThat(player.inventory().item(slot).amount()).isEqualTo(4);
    assertThat(player.inventory().item(slot).lore()).containsExactly("stamped", "ledger");
    assertThat(bonus).singleElement().satisfies((ItemRef made) -> assertThat(made.amount()).isEqualTo(4));
    assertThat(ArtisansLedger.result(player, STICK, new FakeItem(STICK, 1)).lore()).containsExactly("ledger");
    assertThat(CraftingStations.stamp(player, new FakeItem(STICK, 1)).lore()).containsExactly("stamped");
  }

  @Test
  void aStepResolverAddsAStepTheLedgerPlannerCanRun() {
    FieldWorkshop workshop = learn(FieldWorkshop.class, 1);
    player.inventory().setItem(0, new FakeItem(BAMBOO, 2));
    LedgerWorkbench bench = new LedgerWorkbench(workshop);
    assertThat(bench.craftable(player, STICK, List.of(), 0, 5)).isZero();

    subscriptions.add(LedgerWorkbench.addStepResolver((PlayerRef p, Id result) -> result.equals(STICK)
        ? List.of(new EngineRecipeView(TEST, RecipeView.Kind.OTHER, List.of(), Map.of(),
            List.of(RecipeChoice.ofTypes(List.of(BAMBOO))), new FakeItem(STICK, 1)))
        : List.of()));

    assertThat(bench.craftable(player, STICK, List.of(), 0, 5)).isEqualTo(2);
    assertThat(player.inventory().contains(BAMBOO, 2)).isTrue();
  }

  private static ItemRef marked(ItemRef item, String line) {
    ItemRef copy = item.copy();
    List<String> lore = new ArrayList<>(copy.lore());
    lore.add(line);
    copy.setLore(lore);
    return copy;
  }

  private void load(ItemRef template, ItemRef gear, ItemRef material) {
    table.setItem(0, template);
    table.setItem(1, gear);
    table.setItem(2, material);
  }

  private PrepareResultEvent prepare() {
    return adapt.post(new PrepareResultEvent(player, InventoryKind.SMITHING,
        List.of(table.item(0), table.item(1), table.item(2)), null));
  }

  private InventoryClickEvent take() {
    return adapt.post(new InventoryClickEvent(player, InventoryKind.SMITHING, InventoryKind.SMITHING, 3, 3, SlotKind.RESULT,
        ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1, table.item(3), FakeItem.empty()));
  }

  private PlayerSwapHandItemsEvent swap() {
    return adapt.post(new PlayerSwapHandItemsEvent(player, FakeItem.empty(), FakeItem.empty()));
  }

  private ItemRef taken() {
    int slot = player.inventory().first(PICKAXE);
    assertThat(slot).as("reforged piece handed over").isNotNegative();
    return player.inventory().item(slot);
  }

  private void mutate() {
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("crafting", "architect")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("crafting"), registry.getSkill("architect"), "Artisan"))
        .isEqualTo(SkillMutations.Result.MUTATED);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A upgrade = SkillHost.of(registry.getSkill("crafting")).getUpgrades().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
    profile.getData().getSkillLine("crafting").setAdaptation(upgrade, level);
    return upgrade;
  }
}
