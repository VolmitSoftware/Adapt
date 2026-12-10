package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingOffers;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;

/** Golemancy leading Enchanting, first ability: a Gatherer golem holding essence near your enchanting table counts as bookshelves. */
public final class EssenceShelves extends PairAbility<EssenceShelves.Config> {
  public EssenceShelves(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bookshelf"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().essencePerPowerByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().maxPowerByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareItemEnchantEvent e) {
    dropQuote(e.player());
    if (!e.isCancelled() && getActiveLevel(e.player()) > 0) {
      quote(e.player(), null, e.table().center(), false, e);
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
    int essence = 0;
    List<GolemHandle> shelves = new ArrayList<>();
    for (GolemHandle golem : Golems.near(use.player().uuid(), use.center(), getConfig().radius,
        (GolemHandle h) -> Golems.runs(h, GolemCoreType.GATHERER))) {
      int points = Math.max(0, golem.state().essencePoints());
      essence += points;
      if (points > 0) {
        shelves.add(golem);
      }
    }
    int power = Math.min(byLevel(getConfig().maxPowerByLevel, use.level()), essence / Math.max(1, byLevel(getConfig().essencePerPowerByLevel, use.level())));
    if (power <= 0 || !EnchantingOffers.boost(e.offers(), power)) {
      return Outcome.MISSED;
    }
    Loc table = use.center().add(0, 1, 0);
    boolean first = true;
    for (GolemHandle golem : shelves) {
      MobRef body = golem.entity();
      Loc pack = body.location().add(0, body.height() * 0.6D, 0);
      boolean fallback = first;
      cue(table, GolemCues.tether(table, pack, AdaptParticles.GLYPH.type()), FxPriority.AMBIENT, FxKind.AESTHETIC, use.player(),
          (FxEmitter emitter) -> {
            if (fallback) {
              emitter.burst(Particles.ENCHANT, 8, 0.6D);
            }
          });
      first = false;
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Gatherer golems holding essence near your enchanting table count as bookshelves.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Essence levels a golem needs for one point of table power at levels 1, 2 and 3.", impact = "Lower values give more power per golem.")
    int[] essencePerPowerByLevel = {3, 2, 2};
    @ConfigDoc(value = "Most table power golems give at levels 1, 2 and 3.", impact = "Higher values allow stronger offers.")
    int[] maxPowerByLevel = {6, 10, 15};
    @ConfigDoc(value = "Blocks from the table within which Gatherers count.", impact = "Higher values count golems farther away.")
    double radius = 8D;
  }
}
