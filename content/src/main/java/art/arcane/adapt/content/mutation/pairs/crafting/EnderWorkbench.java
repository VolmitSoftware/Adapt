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
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * Crafting leading Rift, first ability: opening any crafting table, a Portable Table included, lends the first slots of
 * your ender chest into your free inventory slots, so the grid and Bulk Artisan batches can use them; what is left
 * goes back when the table closes.
 */
public final class EnderWorkbench extends PairAbility<EnderWorkbench.Config> {
  private final Loans loans = new Loans();

  public EnderWorkbench(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("barrel"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().slotsByLevel, level)), 1);
  }

  @Override
  public void unregister() {
    loans.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryOpenEvent e) {
    PlayerRef player = e.player();
    if (e.kind() == InventoryKind.WORKBENCH && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(InventoryCloseEvent e) {
    if (e.viewKind() == InventoryKind.WORKBENCH) {
      loans.settle(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerQuitEvent e) {
    loans.settle(e.player());
  }

  @Override
  public Outcome run(BlockUse use) {
    int slots = byLevel(getConfig().slotsByLevel, use.level());
    return loans.lend(use.player(), List.of(use.player().enderChest()), slots, slots) > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Crafting tables lend the first slots of your ender chest to your inventory while they are open.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ender chest slots a table reads at levels 1, 2 and 3.", impact = "Higher values reach deeper into the ender chest.")
    int[] slotsByLevel = {9, 18, 27};
  }
}
