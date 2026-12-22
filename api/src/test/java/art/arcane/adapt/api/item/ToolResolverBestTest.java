package art.arcane.adapt.api.item;

import art.arcane.adapt.api.TestStubs;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.ToolKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** {@link ToolResolver#best} picks the fastest serving tool from the hotbar or the whole inventory. */
class ToolResolverBestTest {
  private static final Id EFFICIENCY = Id.minecraft("efficiency");

  @Test
  void theFastestServingToolWinsAndEfficiencyCounts() {
    ItemRef stone = item("minecraft:stone_pickaxe", 0);
    ItemRef diamond = item("minecraft:diamond_pickaxe", 0);
    ItemRef sword = item("minecraft:netherite_sword", 0);
    ItemRef honed = item("minecraft:iron_pickaxe", 2);

    assertThat(ToolResolver.choose(List.of(stone, diamond, sword), (ItemRef item) -> item != sword)).isSameAs(diamond);
    assertThat(ToolResolver.choose(List.of(stone, diamond, honed), (ItemRef item) -> true)).isSameAs(honed);
    assertThat(ToolResolver.choose(List.of(sword), (ItemRef item) -> false)).isNull();
    assertThat(ToolResolver.speed(item("quarry:drill", 0))).isEqualTo(1);
  }

  @Test
  void theHotbarScopeStopsAtTheNinthSlotAndTheInventoryScopeAddsTheOffHand() {
    ItemRef hotbar = item("minecraft:stone_pickaxe", 0);
    ItemRef pack = item("minecraft:diamond_pickaxe", 0);
    ItemRef offHand = item("minecraft:golden_pickaxe", 0);
    PlayerInventoryRef inventory = inventory(Map.of(2, hotbar, 20, pack), offHand);

    assertThat(ToolResolver.candidates(inventory, ToolResolver.Scope.HOTBAR)).containsExactly(hotbar);
    assertThat(ToolResolver.candidates(inventory, ToolResolver.Scope.INVENTORY)).containsExactly(hotbar, pack, offHand);
  }

  @Test
  void theStaticRouteReadsThePlayersInventoryAndTheBlocksState() {
    ItemRef pickaxe = item("minecraft:diamond_pickaxe", 0);
    PlayerInventoryRef inventory = inventory(Map.of(0, pickaxe), empty());
    PlayerRef player = TestStubs.stub(PlayerRef.class, Map.of("inventory", (Object[] args) -> inventory));
    BlockStateRef state = TestStubs.stub(BlockStateRef.class, Map.of("type", (Object[] args) -> Id.minecraft("stone")));
    BlockRef block = TestStubs.stub(BlockRef.class, Map.of("state", (Object[] args) -> state));

    assertThat(ToolResolver.best(player, ToolKind.PICKAXE, block, ToolResolver.Scope.INVENTORY)).isSameAs(pickaxe);
    assertThat(ToolResolver.best(player, ToolKind.AXE, block, ToolResolver.Scope.INVENTORY)).isNull();
  }

  private static PlayerInventoryRef inventory(Map<Integer, ItemRef> slots, ItemRef offHand) {
    return TestStubs.stub(PlayerInventoryRef.class, Map.of(
        "item", (Object[] args) -> slots.getOrDefault((Integer) args[0], empty()),
        "offHand", (Object[] args) -> offHand));
  }

  private static ItemRef empty() {
    return TestStubs.stub(ItemRef.class, Map.of("isEmpty", (Object[] args) -> true));
  }

  private static ItemRef item(String id, int efficiency) {
    Id type = Id.parse(id);
    return TestStubs.stub(ItemRef.class, Map.of("type", (Object[] args) -> type, "isEmpty", (Object[] args) -> false,
        "enchantmentLevel", (Object[] args) -> EFFICIENCY.equals(args[0]) ? efficiency : 0,
        "damage", (Object[] args) -> 0, "maxDamage", (Object[] args) -> 0, "isUnbreakable", (Object[] args) -> false));
  }
}
