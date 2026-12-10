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
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareAnvilEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/** Crafting leading Enchanting, third ability: Masterwork gear costs fewer levels at the anvil. */
public final class MasterworkDiscount extends PairAbility<MasterworkDiscount.Config> {
  private static final int ANVIL_RESULT_SLOT = 2;

  public MasterworkDiscount(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().levelsByLevel, level)), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareAnvilEvent e) {
    PlayerRef player = e.player();
    dropQuote(player);
    if (e.result() == null || e.result().isEmpty() || e.repairCost() <= 1 || !masterwork(e) || getActiveLevel(player) <= 0) {
      return;
    }
    quote(player, null, player.location(), false, e);
  }

  /** Taking the discounted result spends the quote. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryClickEvent e) {
    if (e.viewKind() == InventoryKind.ANVIL && e.rawSlot() == ANVIL_RESULT_SLOT && e.action() != InventoryAction.NOTHING
        && e.currentItem() != null && !e.currentItem().isEmpty()) {
      spendQuote(e.player());
    }
  }

  private static boolean masterwork(PrepareAnvilEvent e) {
    for (ItemRef input : e.inputs()) {
      if (Forging.isMasterwork(input)) {
        return true;
      }
    }
    return false;
  }

  @Override
  public Outcome run(BlockUse use) {
    PrepareAnvilEvent e = context(PrepareAnvilEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    e.setRepairCost(Math.max(1, e.repairCost() - byLevel(getConfig().levelsByLevel, use.level())));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Combining Masterwork gear at an anvil costs fewer levels, on top of Anvil Savant.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Levels taken off each anvil combine at levels 1, 2 and 3.", impact = "Higher values make Masterwork gear cheaper to work.")
    int[] levelsByLevel = {1, 2, 3};
  }
}
