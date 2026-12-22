package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingOffers;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;

/** Enchanting leading Crafting, second ability: enchanting table offers on Masterwork gear gain bookshelf power. */
public final class MasterworkOffers extends PairAbility<MasterworkOffers.Config> {
  private static final Rgb MASTERWORK_GOLD = Rgb.of(0xF2C14E);

  public MasterworkOffers(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("netherite_scrap"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().powerByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareItemEnchantEvent e) {
    PlayerRef player = e.player();
    dropQuote(player);
    if (getActiveLevel(player) <= 0 || e.offers().isEmpty() || CraftingMasterwork.bonus(e.item()) == null) {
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
    if (e == null || !EnchantingOffers.boost(e.offers(), byLevel(getConfig().powerByLevel, use.level()))) {
      return Outcome.MISSED;
    }
    EnchantingCues.commit(use.player(), e.offers());
    EnchantingCues.glyphStreams(this, e.table(), List.of(FxAnchors.hand(use.player(), Hand.MAIN_HAND).position()),
        "glyph", MASTERWORK_GOLD, use.player(), (FxEmitter ignored) -> fx(use.center(), FxPriority.AMBIENT, FxKind.AESTHETIC, use.player())
            .particle(Particles.ENCHANT, 8, 0, 0.4D, 0, 0.5D, 0.05D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Enchanting table offers on Masterwork gear gain extra bookshelf power.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bookshelf power added at levels 1, 2 and 3.", impact = "Higher values give better offers.")
    int[] powerByLevel = {4, 8, 12};
  }
}
