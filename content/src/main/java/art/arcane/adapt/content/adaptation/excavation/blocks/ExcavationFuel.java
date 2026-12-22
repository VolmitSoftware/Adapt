package art.arcane.adapt.content.adaptation.excavation.blocks;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDefaultCost;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.FuelUse;
import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Dirt, sand and gravel from anywhere in the inventory, any mix of them. */
public class ExcavationFuel extends FuelBlock<ExcavationFuel.Config> {
  private static final Set<Id> SOIL = Set.of(Id.minecraft("dirt"), Id.minecraft("sand"), Id.minecraft("red_sand"),
      Id.minecraft("gravel"));
  private static final Map<Object, SoilSource> SOURCES = new ConcurrentHashMap<>();

  /** A soil store outside the inventory, such as the Spoil Satchel; {@code take} is one transaction. */
  public interface SoilSource {
    int available(PlayerRef p);

    int take(PlayerRef p, int amount);
  }

  public ExcavationFuel() {
    super(SkillExcavation.ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("dirt"));
  }

  @Override
  public boolean canPay(FuelUse use) {
    return available(use.player()) >= getConfig().amount;
  }

  @Override
  public boolean pay(FuelUse use) {
    return payAmount(use.player(), use.payer(), getConfig().amount);
  }

  /** {@link #payAmount}: spends {@code amount} soil through the payer's item cost. */
  public boolean spend(PlayerRef player, Adaptation<?> payer, int amount) {
    return payAmount(player, payer, amount);
  }

  /**
   * Pays {@code amount} dirt, sand or gravel, from the inventory first and then the added soil sources, through
   * {@code payer}'s item cost; all or nothing.
   */
  public boolean payAmount(PlayerRef player, Adaptation<?> payer, int amount) {
    if (amount <= 0) {
      return true;
    }
    if (available(player) < amount) {
      return false;
    }
    Map<Id, Integer> soil = soil(player.inventory());
    ItemRef unit = null;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && !item.isEmpty() && soil.containsKey(item.type())) {
        unit = item.copy();
        unit.setAmount(1);
        break;
      }
    }
    if (unit == null) {
      unit = AdaptApi.platform().host().items().create(Id.minecraft("dirt"), 1);
    }
    AbilityDefaultCost take = () -> {
      int remaining = amount;
      for (Map.Entry<Id, Integer> entry : soil.entrySet()) {
        if (remaining <= 0) {
          break;
        }
        remaining -= player.inventory().removeItem(entry.getKey(), Math.min(remaining, entry.getValue()));
      }
      if (remaining > 0) {
        remaining -= takeFromSources(player, remaining);
      }
      return remaining <= 0;
    };
    return payer.payItemCost(player, "fuel", unit, amount, take);
  }

  /** Adds a soil store drawn from after the inventory until the subscription is cancelled. */
  public static Subscription addSource(SoilSource source) {
    Object key = new Object();
    SOURCES.put(key, source);
    return () -> SOURCES.remove(key, source);
  }

  /** Takes up to {@code amount} soil from the added sources only, in order; returns how much was taken. */
  public static int takeFromSources(PlayerRef player, int amount) {
    int taken = 0;
    for (SoilSource source : SOURCES.values()) {
      if (taken >= amount) {
        break;
      }
      taken += Math.max(0, Math.min(amount - taken, source.take(player, amount - taken)));
    }
    return taken;
  }

  /** Soil the player can pay: the inventory's dirt, sand and gravel plus every source's. */
  public static int available(PlayerRef player) {
    int held = 0;
    for (int count : soil(player.inventory()).values()) {
      held += count;
    }
    for (SoilSource source : SOURCES.values()) {
      held += Math.max(0, source.available(player));
    }
    return held;
  }

  private static Map<Id, Integer> soil(PlayerInventoryRef inventory) {
    Map<Id, Integer> counts = new LinkedHashMap<>();
    for (ItemRef item : inventory.contents()) {
      if (item != null && !item.isEmpty() && SOIL.contains(item.type())) {
        counts.merge(item.type(), item.amount(), Integer::sum);
      }
    }
    return counts;
  }

  @Override
  public Map<String, String> phraseValues() {
    return Map.of("amount", String.valueOf(getConfig().amount));
  }

  @ConfigDescription("8 dirt, sand or gravel.")
  public static class Config extends FuelBlock.Config {
    @ConfigDoc(value = "Dirt, sand or gravel taken per use.", impact = "Higher values cost more soil.")
    int amount = 8;
  }
}
