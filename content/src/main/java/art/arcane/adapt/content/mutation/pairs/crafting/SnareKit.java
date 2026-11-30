package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Crafting leading Hunter, second ability: the Hunter's Snare recipe makes more snares, and a craft that rolls
 * Masterwork makes extra ones on top.
 */
public final class SnareKit extends PairAbility<SnareKit.Config> {
  static final Id RECIPE = Id.adapt("hunter-snare");

  public SnareKit(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("string"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().snaresByLevel, level)), 1);
    statLore(v, Format.f(byLevel(getConfig().masterworkExtraByLevel, level)), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    if (RECIPE.equals(e.recipeKey()) && Refunds.takes(e) && !Refunds.batch(e) && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    CraftItemEvent e = context(CraftItemEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    ItemRef snares = e.currentItem();
    int count = byLevel(getConfig().snaresByLevel, use.level());
    if (ThreadLocalRandom.current().nextDouble() < Forging.chance(use.player())) {
      count += byLevel(getConfig().masterworkExtraByLevel, use.level());
    }
    if (count <= snares.amount()) {
      return Outcome.MISSED;
    }
    e.setCurrentItem(snares.copyWithAmount(Math.min(snares.maxStackSize(), count)));
    return Outcome.INSTANT;
  }

  @ConfigDescription("The Hunter's Snare recipe makes more snares, and a Masterwork roll makes extra ones.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Snares one craft makes at levels 1, 2 and 3.", impact = "Higher values make more snares per craft.")
    int[] snaresByLevel = {3, 4, 5};
    @ConfigDoc(value = "Extra snares when the craft rolls Masterwork at levels 1, 2 and 3.", impact = "Higher values reward Masterwork more.")
    int[] masterworkExtraByLevel = {1, 2, 3};
  }
}
