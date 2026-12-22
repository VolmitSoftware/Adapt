package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.api.world.MerchantPort;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.platform.entity.EntityRef;
import com.destroystokyo.paper.entity.villager.Reputation;
import org.bukkit.entity.AbstractVillager;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Villager;
import org.bukkit.inventory.MerchantRecipe;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Merchant restock and gossip on Bukkit. Price hooks are not available here ({@link #available()} is false): content
 * keeps its trade events.
 */
public final class BukkitMerchantPort implements MerchantPort {
  private static volatile boolean paperRestock = true;
  private static volatile boolean paperReputation = true;

  @Override
  public boolean restock(EntityRef merchant) {
    Entity handle = merchant == null ? null : BukkitRefs.entity(merchant);
    if (!(handle instanceof AbstractVillager trader)) {
      return false;
    }
    if (trader instanceof Villager villager && paperRestock) {
      try {
        villager.restock();
        return true;
      } catch (NoSuchMethodError absent) {
        paperRestock = false;
      }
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
    if (!(handle instanceof Villager target) || player == null || !paperReputation) {
      return false;
    }
    try {
      target.setReputation(player, new Reputation());
      return true;
    } catch (NoSuchMethodError | NoClassDefFoundError absent) {
      paperReputation = false;
      return false;
    }
  }
}
