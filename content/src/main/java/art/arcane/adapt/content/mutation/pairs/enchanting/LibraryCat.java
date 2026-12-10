package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingOffers;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.UUID;

/** Enchanting leading Taming, second ability: your cat sitting by the enchanting table adds bookshelf power. */
public final class LibraryCat extends PairAbility<LibraryCat.Config> {
  private static final Id CAT = Id.minecraft("cat");

  public LibraryCat(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("string"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().powerByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareItemEnchantEvent e) {
    PlayerRef player = e.player();
    dropQuote(player);
    if (getActiveLevel(player) <= 0 || e.offers().isEmpty()) {
      return;
    }
    Loc table = e.table().center();
    double r = getConfig().radius;
    UUID owner = player.uuid();
    List<EntityRef> cats = table.world().entitiesIn(Box.around(table.position(), r, r, r),
        (EntityRef entity) -> CAT.equals(entity.type()) && owner.equals(entity.tameOwner())
            && AdaptApi.platform().host().animals().isSitting(entity));
    if (cats.isEmpty()) {
      return;
    }
    quote(player, cats.getFirst(), table, false, e);
  }

  /** Enchanting the item spends the quote. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EnchantItemEvent e) {
    spendQuote(e.player());
  }

  @Override
  public Outcome run(BlockUse use) {
    PrepareItemEnchantEvent e = context(PrepareItemEnchantEvent.class);
    if (e == null || !EnchantingOffers.boost(e.offers(), byLevel(getConfig().powerByLevel, use.level()))) {
      return Outcome.MISSED;
    }
    EnchantingCues.commit(use.player(), e.offers());
    if (use.target() != null) {
      Loc cat = use.target().location().add(0, 0.5D, 0);
      EnchantingCues.glyphStreams(this, e.table(), List.of(cat.position()), "glyph", null, use.player(),
          (FxEmitter ignored) -> fx(cat, FxPriority.AMBIENT, FxKind.AESTHETIC, use.player())
              .particle(Particles.ENCHANT, 6, 0, 0.3D, 0, 0.3D, 0.05D));
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Your cat sitting near the enchanting table adds bookshelf power to its offers.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bookshelf power the cat adds at levels 1, 2 and 3.", impact = "Higher values give better offers.")
    int[] powerByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks from the table the cat may sit.", impact = "Higher values let the cat sit farther away.")
    double radius = 3D;
  }
}
