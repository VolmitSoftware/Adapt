package art.arcane.adapt.content.adaptation.herbalism.blocks;

import art.arcane.adapt.api.ability.AbilityDefaultCost;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.mutation.FuelUse;
import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismSeedSower;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.LinkedHashMap;
import java.util.Map;

/** Seeds and crop produce from anywhere in the inventory, any mix of them. */
public class HerbalismFuel extends FuelBlock<HerbalismFuel.Config> {
  public HerbalismFuel() {
    super(SkillHerbalism.ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("wheat_seeds"));
  }

  @Override
  public boolean canPay(FuelUse use) {
    return held(fuel(use.player().inventory().contents())) >= getConfig().amount;
  }

  @Override
  public boolean pay(FuelUse use) {
    return take(use.player(), use.payer(), getConfig().amount);
  }

  /** {@link #take} for this block's caller. */
  public boolean spend(PlayerRef player, Adaptation<?> payer, int amount) {
    return take(player, payer, amount);
  }

  /**
   * Takes {@code amount} seeds or crop produce, any mix, from the player's inventory through {@code payer}'s item
   * cost; false and nothing taken when the player holds fewer.
   */
  public static boolean take(PlayerRef player, Adaptation<?> payer, int amount) {
    if (amount <= 0) {
      return amount == 0;
    }
    Map<Id, Integer> fuel = fuel(player.inventory().contents());
    if (held(fuel) < amount) {
      return false;
    }
    ItemRef unit = null;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && !item.isEmpty() && fuel.containsKey(item.type())) {
        unit = item.copy();
        unit.setAmount(1);
        break;
      }
    }
    AbilityDefaultCost cost = () -> remove(player.inventory(), fuel, amount) >= amount;
    return payer.payItemCost(player, "fuel", unit, amount, cost);
  }

  /** Takes up to {@code amount} seeds or crop produce from a container; the count taken. */
  public static int takeFrom(InventoryRef inventory, int amount) {
    if (amount <= 0) {
      return 0;
    }
    return remove(inventory, fuel(inventory.contents()), amount);
  }

  private static int remove(InventoryRef inventory, Map<Id, Integer> fuel, int amount) {
    int taken = 0;
    for (Map.Entry<Id, Integer> entry : fuel.entrySet()) {
      if (taken >= amount) {
        break;
      }
      taken += inventory.removeItem(entry.getKey(), Math.min(amount - taken, entry.getValue()));
    }
    return taken;
  }

  private static int held(Map<Id, Integer> fuel) {
    int held = 0;
    for (int count : fuel.values()) {
      held += count;
    }
    return held;
  }

  private static Map<Id, Integer> fuel(Iterable<ItemRef> items) {
    Map<Id, Integer> counts = new LinkedHashMap<>();
    for (ItemRef item : items) {
      if (item == null || item.isEmpty()) {
        continue;
      }
      Id type = item.type();
      if (HerbalismSeedSower.cropType(type) != null || HerbalismGrowables.isProduce(type)) {
        counts.merge(type, item.amount(), Integer::sum);
      }
    }
    return counts;
  }

  @Override
  public Map<String, String> phraseValues() {
    return Map.of("amount", String.valueOf(getConfig().amount));
  }

  @ConfigDescription("3 seeds or crops.")
  public static class Config extends FuelBlock.Config {
    @ConfigDoc(value = "Seeds or crops taken per use.", impact = "Higher values cost more of the harvest.")
    int amount = 3;
  }
}
