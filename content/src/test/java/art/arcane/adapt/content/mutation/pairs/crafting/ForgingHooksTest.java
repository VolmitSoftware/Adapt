package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.crafting.CraftOutput;
import art.arcane.adapt.content.adaptation.crafting.CrafterHeld;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafter marks on worn armor, held marked items and level-scaled pair recipe yields. */
class ForgingHooksTest {
  private static final DataKey<Integer> RESERVE = DataKey.adapt("masterwork_reserve", DataCodecs.INT);
  private static final Id RECIPE = Id.adapt("forging-hooks-test");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillCrafting.class, SkillAxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void onlyTheWearersOwnMarkedArmorIsListedAndWornDown() {
    ItemRef chest = FakeItem.tool("iron_chestplate", 240);
    Forging.stamp(chest, bench.player);
    chest.data().set(RESERVE, 4);
    ItemRef legs = FakeItem.tool("iron_leggings", 225);
    bench.player.inventory().setArmor(EquipmentSlot.CHEST, chest);
    bench.player.inventory().setArmor(EquipmentSlot.LEGS, legs);

    List<ItemRef> marked = Forging.markedArmor(bench.player);

    assertThat(marked).hasSize(1);
    assertThat(Forging.wear(bench.player, marked, 10)).isTrue();
    ItemRef worn = bench.player.inventory().armor(EquipmentSlot.CHEST);
    assertThat(worn.data().get(RESERVE)).isZero();
    assertThat(worn.damage()).isEqualTo(6);
    assertThat(Forging.wear(bench.player, Forging.markedArmor(bench.player), 1000)).isFalse();
    assertThat(bench.player.inventory().armor(EquipmentSlot.CHEST).damage()).isEqualTo(6);
  }

  @Test
  void aHeldMarkedItemRunsTheEffectUntilItLeavesTheHand() {
    PairAbility<?> owner = learn(1);
    List<String> calls = new ArrayList<>();
    Subscription tracked = CrafterHeld.track(owner, (ItemRef item) -> item.type().equals(Id.minecraft("iron_axe")),
        (PlayerRef p, ItemRef item) -> calls.add("hold"), (PlayerRef p) -> calls.add("release"));
    CrafterHeld.Listener listener = new CrafterHeld.Listener();
    try {
      ItemRef axe = FakeItem.tool("iron_axe", 250);
      bench.player.holding(axe);
      listener.on(new PlayerItemHeldEvent(bench.player, 0, 0));
      bench.advance(1);
      assertThat(calls).isEmpty();

      Forging.stamp(axe, bench.player);
      bench.player.holding(axe);
      listener.on(new PlayerItemHeldEvent(bench.player, 0, 0));
      bench.advance(1);
      listener.on(new PlayerItemHeldEvent(bench.player, 0, 0));
      bench.advance(1);
      assertThat(calls).containsExactly("hold");

      listener.on(new PlayerQuitEvent(bench.player));
      assertThat(calls).containsExactly("hold", "release");
    } finally {
      tracked.cancel();
    }
  }

  @Test
  void aLevelYieldRecipeIsSizedAndMarkedFromItsMinimumLevel() {
    PairAbility<?> owner = learn(1);
    CraftOutput.byLevel(owner, RECIPE, new int[] {2, 4, 6}, 2);
    CraftOutput.Listener listener = new CraftOutput.Listener();

    PrepareItemCraftEvent low = prepare();
    listener.on(low);
    CraftItemEvent refused = craft();
    listener.on(refused);
    assertThat(low.result().isEmpty()).isTrue();
    assertThat(refused.isCancelled()).isTrue();

    bench.kit.learn("crafting", "axes", AbilitySlot.FIRST, 2);
    PrepareItemCraftEvent high = prepare();
    listener.on(high);
    assertThat(high.result().amount()).isEqualTo(4);
    assertThat(Forging.craftedBy(high.result(), bench.player)).isTrue();
  }

  private PairAbility<?> learn(int level) {
    bench.ability("crafting", "axes", AbilitySlot.FIRST, level);
    return (PairAbility<?>) bench.kit.adaptation("crafting", "axes", AbilitySlot.FIRST).getSignature();
  }

  private PrepareItemCraftEvent prepare() {
    return new PrepareItemCraftEvent(bench.player, List.of(), RECIPE, CraftItemEvent.RecipeKind.SHAPED, false,
        new FakeItem(Id.minecraft("flint"), 1));
  }

  private CraftItemEvent craft() {
    return new CraftItemEvent(bench.player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1,
        new FakeItem(Id.minecraft("flint"), 1), FakeItem.empty(), RECIPE, CraftItemEvent.RecipeKind.SHAPED, List.of());
  }
}
