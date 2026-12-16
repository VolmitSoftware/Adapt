package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingSoulVault;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Rift, second ability: Soulbound Rift sends linked items to the ender chest on death. */
class SoulboundRiftTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillRift.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void oneLinkedItemGoesToTheEnderChestAtTheFirstLevel() {
    bench.ability("enchanting", "rift", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("enchanting", "rift", AbilitySlot.SECOND, SoulboundRift.class)).isNotNull();

    PlayerDeathEvent death = die(linked("diamond_sword"), linked("diamond_pickaxe"), FakeItem.of("dirt"));

    assertThat(death.drops()).hasSize(2);
    assertThat(bench.player.enderChest().item(0).type().path()).isEqualTo("diamond_sword");
  }

  @Test
  void theTopLevelSavesThreeButOnlyNowAndThen() {
    bench.ability("enchanting", "rift", AbilitySlot.SECOND, 3);

    assertThat(die(linked("diamond_sword"), linked("diamond_pickaxe"), linked("diamond_axe")).drops()).isEmpty();
    assertThat(die(linked("iron_sword")).drops()).hasSize(1);
  }

  @Test
  void aPlayerAlreadyDeadWhenTheDeathIsPostedStillSavesTheItem() {
    bench.ability("enchanting", "rift", AbilitySlot.SECOND, 1);
    bench.player.setDead(true);

    PlayerDeathEvent death = die(linked("diamond_pickaxe"));

    assertThat(death.drops()).isEmpty();
    assertThat(bench.player.enderChest().item(0).type().path()).isEqualTo("diamond_pickaxe");
  }

  @Test
  void keepingInventoryAtHighestPriorityDoesNotCopyTheLinkedItem() {
    bench.ability("enchanting", "rift", AbilitySlot.SECOND, 1);
    bench.adapt.bus().register(this, PlayerDeathEvent.class, EventPriority.HIGHEST, e -> e.setKeepInventory(true));
    ItemRef sword = linked("diamond_sword");

    PlayerDeathEvent death = die(sword);

    assertThat(death.drops()).containsExactly(sword);
    assertThat(bench.player.enderChest().contains(sword.type(), 1)).isFalse();
  }

  @Test
  void unlinkedItemsStillDrop() {
    bench.ability("enchanting", "rift", AbilitySlot.SECOND, 3);

    assertThat(die(FakeItem.tool("diamond_sword", 1561)).drops()).hasSize(1);
  }

  private static ItemRef linked(String type) {
    ItemRef item = FakeItem.tool(type, 1561).enchant("unbreaking", 1);
    EnchantingSoulVault.link(item, "token-" + type);
    return item;
  }

  private PlayerDeathEvent die(ItemRef... items) {
    return bench.adapt.post(new PlayerDeathEvent(bench.player, null, null, null, DamageCause.FALL,
        new ArrayList<>(List.of(items)), 0, false, false, 0, 0, 0));
  }
}
