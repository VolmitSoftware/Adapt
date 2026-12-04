package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.inventory.EnchantOffer;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The player actions the Enchanting ability tests repeat. */
final class Moves {
  private Moves() {
  }

  /** Learns Umbral Form, which lends Shadowmeld on the mutated Stealth line, as a player who melds there holds it. */
  static void shadowmeld(SignatureBench bench) {
    bench.upgrade("stealth", UmbralForm.class, 1);
  }

  /** An enchanted book storing {@code enchant} at {@code level}. */
  static FakeItem book(String enchant, int level) {
    FakeItem book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(Id.minecraft(enchant), level);
    return book;
  }

  /** An enchanting table two blocks east of the bench player. */
  static BlockRef table(SignatureBench bench) {
    bench.world.set(2, SignatureBench.Y, 0, "enchanting_table");
    return bench.world.blockAt(2, SignatureBench.Y, 0);
  }

  /** The bench player sneak right-clicks the enchanting table with their main hand. */
  static PlayerInteractEvent sneakClickTable(SignatureBench bench) {
    bench.player.setSneaking(true);
    BlockRef table = table(bench);
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), table, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  /** The table offers {@code offers} for {@code item}. */
  static PrepareItemEnchantEvent prepare(SignatureBench bench, ItemRef item, EnchantOffer... offers) {
    return bench.adapt.post(new PrepareItemEnchantEvent(bench.player, table(bench), item, 0, new ArrayList<>(List.of(offers))));
  }

  /** The bench player picks button {@code button} for {@code item}, costing {@code cost} levels. */
  static EnchantItemEvent enchant(SignatureBench bench, ItemRef item, int button, int cost, Map<Id, Integer> enchants) {
    return bench.adapt.post(new EnchantItemEvent(bench.player, table(bench), item, button, enchants, cost));
  }

  /** Quick-Click Enchant: {@code cursor} clicked onto {@code current} in the player's inventory. */
  static InventoryClickEvent bookClick(SignatureBench bench, ItemRef current, ItemRef cursor) {
    return bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.CRAFTING, InventoryKind.PLAYER, 10, 10,
        SlotKind.CONTAINER, ClickKind.LEFT, InventoryAction.SWAP_WITH_CURSOR, -1, current, cursor));
  }

  /** {@code killer} kills {@code victim}, which drops {@code experience}. */
  static EntityDeathEvent death(SignatureBench bench, LivingRef victim, PlayerRef killer, int experience) {
    return bench.adapt.post(new EntityDeathEvent(victim, killer, killer, killer, DamageCause.ENTITY_ATTACK,
        new ArrayList<>(), experience));
  }

  /** {@code victim} takes {@code damage} of {@code cause}. */
  static EntityDamageEvent hurt(SignatureBench bench, LivingRef victim, DamageCause cause, String type, double damage) {
    return bench.adapt.post(new EntityDamageEvent(victim, cause, Id.minecraft(type), damage, FinalDamage.IDENTITY));
  }

  /** {@code attacker} hits {@code victim} for {@code damage}. */
  static EntityDamageByEntityEvent hit(SignatureBench bench, LivingRef attacker, LivingRef victim, double damage) {
    return bench.adapt.post(new EntityDamageByEntityEvent(victim, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }
}
