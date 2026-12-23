package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.world.MerchantPort;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.util.common.compat.PaperCompat;
import org.bukkit.entity.AbstractVillager;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantInventory;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Merchant prices, restock and gossip on Bukkit. Price hooks run as the trade window opens: the server has set a
 * villager's special prices by then, and sends the offers right after.
 */
public final class BukkitMerchantPort implements MerchantPort, Listener {
  private static final List<PriceHook> HOOKS = new CopyOnWriteArrayList<>();

  static BukkitMerchantPort install(Plugin plugin) {
    BukkitMerchantPort port = new BukkitMerchantPort();
    plugin.getServer().getPluginManager().registerEvents(port, plugin);
    return port;
  }

  void uninstall() {
    HandlerList.unregisterAll(this);
  }

  @Override
  public boolean available() {
    return true;
  }

  @Override
  public Subscription onPrices(PriceHook hook) {
    if (hook == null) {
      return Subscription.NONE;
    }
    HOOKS.add(hook);
    return () -> HOOKS.remove(hook);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void on(InventoryOpenEvent event) {
    if (HOOKS.isEmpty() || !(event.getPlayer() instanceof Player player)
        || !(event.getInventory() instanceof MerchantInventory window)
        || !(window.getMerchant() instanceof Villager villager)) {
      return;
    }
    PlayerRef trader = BukkitRefs.player(player);
    EntityRef merchant = BukkitRefs.entity(villager);
    for (MerchantRecipe recipe : villager.getRecipes()) {
      List<ItemStack> costs = recipe.getIngredients();
      if (costs.isEmpty()) {
        continue;
      }
      int special = recipe.getSpecialPrice();
      for (PriceHook hook : HOOKS) {
        special = hook.specialPrice(trader, merchant, BukkitRefs.item(recipe.getResult()), costs.get(0).getAmount(), special);
      }
      recipe.setSpecialPrice(special);
    }
  }

  @Override
  public boolean restock(EntityRef merchant) {
    Entity handle = merchant == null ? null : BukkitRefs.entity(merchant);
    if (!(handle instanceof AbstractVillager trader)) {
      return false;
    }
    if (trader instanceof Villager villager && PaperCompat.restock(villager)) {
      return true;
    }
    List<MerchantRecipe> refilled = new ArrayList<>(trader.getRecipes().size());
    for (MerchantRecipe recipe : trader.getRecipes()) {
      recipe.setUses(0);
      refilled.add(recipe);
    }
    trader.setRecipes(refilled);
    return true;
  }

  @Override
  public boolean forgetGossip(EntityRef villager, UUID player) {
    Entity handle = villager == null ? null : BukkitRefs.entity(villager);
    return handle instanceof Villager target && player != null && PaperCompat.clearReputation(target, player);
  }
}
