package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingBooks;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingOffers;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/** Enchanting leading Rift, first ability: enchanted books in your ender chest add bookshelf power at any table. */
public final class EnderShelf extends PairAbility<EnderShelf.Config> {
  public EnderShelf(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chiseled_bookshelf"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maximumShelvesByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareItemEnchantEvent e) {
    PlayerRef player = e.player();
    dropQuote(player);
    if (getActiveLevel(player) <= 0 || e.offers().isEmpty()) {
      return;
    }
    quote(player, null, e.table().center(), false, e);
  }

  /** Enchanting the item spends the quote. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EnchantItemEvent e) {
    spendQuote(e.player());
  }

  @Override
  public Outcome run(BlockUse use) {
    PrepareItemEnchantEvent e = context(PrepareItemEnchantEvent.class);
    InventoryRef chest = use.player().enderChest();
    if (e == null || chest == null) {
      return Outcome.MISSED;
    }
    int books = 0;
    for (int slot = 0; slot < chest.size(); slot++) {
      ItemRef item = chest.item(slot);
      if (item != null && EnchantingBooks.ENCHANTED_BOOK.equals(item.type())) {
        books += item.amount();
      }
    }
    int shelves = Math.min(byLevel(getConfig().maximumShelvesByLevel, use.level()), books / Math.max(1, getConfig().booksPerShelf));
    if (shelves <= 0 || !EnchantingOffers.boost(e.offers(), shelves)) {
      return Outcome.MISSED;
    }
    EnchantingCues.commit(use.player(), e.offers());
    Vec3 rift = e.table().center().position().add(1.2D, 0.6D, 0D);
    EnchantingCues.glyphStreams(this, e.table(), List.of(rift), "rift", null, use.player(), (FxEmitter fx) -> fx
        .particle(Particles.PORTAL, 10, 0, 0.4D, 0, 0.5D, 0.1D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Enchanted books kept in your ender chest add bookshelf power at any enchanting table.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Books that make up one bookshelf.", impact = "Lower values need fewer books.")
    int booksPerShelf = 2;
    @ConfigDoc(value = "Most bookshelves the ender chest counts as at levels 1, 2 and 3.", impact = "Higher values allow better offers.")
    int[] maximumShelvesByLevel = {6, 10, 15};
  }
}
