package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareAnvilEvent;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Swords, second ability: Heirloom Ink cheapens anvil work on heirloom swords. */
class HeirloomInkTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillSwords.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void anHeirloomCostsAQuarterLessAtTheFirstLevel() {
    bench.ability("enchanting", "swords", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("enchanting", "swords", AbilitySlot.SECOND, HeirloomInk.class)).isNotNull();

    assertThat(anvil(heirloom(), 8).repairCost()).isLessThan(anvil(FakeItem.tool("iron_sword", 250), 8).repairCost());
  }

  @Test
  void theTopLevelHalvesTheCost() {
    bench.ability("enchanting", "swords", AbilitySlot.SECOND, 3);

    assertThat(anvil(heirloom(), 8).repairCost()).isLessThanOrEqualTo(4);
  }

  @Test
  void levelsThePlatformChargesAboveTheQuoteAreHandedBack() {
    bench.ability("enchanting", "swords", AbilitySlot.SECOND, 3);
    bench.player.setLevel(30);
    anvil(heirloom(), 5);

    take();
    bench.player.setLevel(25);
    bench.advance(1);

    assertThat(bench.player.level()).isEqualTo(27);
  }

  @Test
  void aChargeThatAlreadyFollowedTheQuoteIsLeftAlone() {
    bench.ability("enchanting", "swords", AbilitySlot.SECOND, 3);
    bench.player.setLevel(30);
    anvil(heirloom(), 5);

    take();
    bench.player.setLevel(27);
    bench.advance(1);

    assertThat(bench.player.level()).isEqualTo(27);
  }

  @Test
  void aPrepareRefiredWithinTheCooldownKeepsTheQuoteUntilTheTake() {
    bench.ability("enchanting", "swords", AbilitySlot.SECOND, 3);
    PairCooldowns.set(bench.handler("enchanting", "swords", AbilitySlot.SECOND, HeirloomInk.class), 60_000L);
    bench.player.setLevel(30);
    anvil(heirloom(), 5);

    assertThat(anvil(heirloom(), 5).repairCost()).isLessThan(5);
    take();
    bench.player.setLevel(25);
    bench.advance(1);

    assertThat(bench.player.level()).isEqualTo(27);
  }

  @Test
  void theCooldownStartsWhenTheResultIsTaken() {
    bench.ability("enchanting", "swords", AbilitySlot.SECOND, 3);
    PairCooldowns.set(bench.handler("enchanting", "swords", AbilitySlot.SECOND, HeirloomInk.class), 60_000L);
    int quoted = anvil(heirloom(), 8).repairCost();
    take();

    assertThat(anvil(heirloom(), 8).repairCost()).isGreaterThan(quoted);
  }

  @Test
  void aJobLeftUntakenSpendsNoCooldown() {
    bench.ability("enchanting", "swords", AbilitySlot.SECOND, 3);
    PairCooldowns.set(bench.handler("enchanting", "swords", AbilitySlot.SECOND, HeirloomInk.class), 60_000L);
    anvil(heirloom(), 8);
    bench.adapt.post(new InventoryCloseEvent(bench.player, InventoryKind.ANVIL));

    assertThat(anvil(heirloom(), 8).repairCost()).isLessThanOrEqualTo(4);
  }

  @Test
  void anOrdinarySwordPaysInFull() {
    bench.ability("enchanting", "swords", AbilitySlot.SECOND, 3);

    assertThat(anvil(FakeItem.tool("iron_sword", 250), 8).repairCost()).isGreaterThan(4);
  }

  private static ItemRef heirloom() {
    ItemRef sword = FakeItem.tool("iron_sword", 250);
    sword.data().set(DataKey.adapt("heirloom_edge", DataCodecs.BYTE), (byte) 1);
    sword.data().set(DataKey.adapt("heirloom_edge_bonus", DataCodecs.DOUBLE), 1D);
    return sword;
  }

  private void take() {
    bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.ANVIL, InventoryKind.ANVIL, 2, 2, SlotKind.RESULT,
        ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1, FakeItem.tool("iron_sword", 250), FakeItem.empty()));
  }

  private PrepareAnvilEvent anvil(ItemRef sword, int cost) {
    return bench.adapt.post(new PrepareAnvilEvent(bench.player, InventoryKind.ANVIL, List.of(sword, Moves.book("sharpness", 1)),
        sword.copy(), "", cost));
  }
}
