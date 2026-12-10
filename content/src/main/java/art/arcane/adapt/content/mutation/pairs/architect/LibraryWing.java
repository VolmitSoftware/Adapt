package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingOffers;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Architect leading Enchanting, first ability: bookshelves you placed near an enchanting table power it, not only the
 * ring two blocks out, so the table can sit in a real library. It still counts at most 15 shelves.
 */
public final class LibraryWing extends PairAbility<LibraryWing.Config> {
  private static final Id BOOKSHELF = Id.minecraft("bookshelf");
  private static final int MAX_SHELVES = 15;
  private final PlacedBlocks shelves = new PlacedBlocks(256);

  public LibraryWing(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bookshelf"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (BOOKSHELF.equals(e.block().type()) && getActiveLevel(e.player()) > 0) {
      shelves.record(e.player(), e.block());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemEnchantEvent e) {
    PlayerRef player = e.player();
    dropQuote(player);
    if (getActiveLevel(player) > 0 && e.bonus() < MAX_SHELVES && !shelves.isEmpty()) {
      quote(player, null, e.table().center(), false, e);
    }
  }

  /** Enchanting the item spends the quote. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EnchantItemEvent e) {
    spendQuote(e.player());
  }

  @Override
  public Outcome run(BlockUse use) {
    PrepareItemEnchantEvent e = context(PrepareItemEnchantEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    double reach = byLevel(getConfig().reachByLevel, use.level());
    BlockRef table = e.table();
    List<Vec3> counted = new ArrayList<>();
    for (BlockRef shelf : shelves.recent(use.player().uuid(), Long.MAX_VALUE)) {
      if (shelf.world().equals(table.world()) && shelf.center().distanceSquared(table.center()) <= reach * reach) {
        counted.add(shelf.center().position());
      }
    }
    int extra = Math.min(MAX_SHELVES, counted.size()) - e.bonus();
    if (extra <= 0 || !EnchantingOffers.boost(e.offers(), extra)) {
      return Outcome.MISSED;
    }
    EnchantingCues.glyphStreams(this, table, counted, "glyph", null, use.player(), (FxEmitter fallback) -> {
    });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Bookshelves you placed farther from an enchanting table still power it, up to 15.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far your shelves may be from the table at levels 1, 2 and 3, in blocks.", impact = "Higher values power tables from bigger libraries.")
    double[] reachByLevel = {8D, 12D, 16D};
  }
}
