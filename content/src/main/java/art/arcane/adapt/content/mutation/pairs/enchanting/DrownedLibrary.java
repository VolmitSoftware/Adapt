package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingOffers;
import art.arcane.adapt.content.adaptation.enchanting.OfferPicks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.inventory.EnchantOffer;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Enchanting leading Seaborne, first ability: an enchanting table under water counts prismarine, sea lanterns and
 * conduits as bookshelves, and its offers lean toward water enchantments.
 */
public final class DrownedLibrary extends PairAbility<DrownedLibrary.Config> {
  private static final Id WATER = Id.minecraft("water");
  private static final Set<Id> SEA_BLOCKS = Set.of(Id.minecraft("prismarine"), Id.minecraft("prismarine_bricks"),
      Id.minecraft("dark_prismarine"), Id.minecraft("sea_lantern"), Id.minecraft("conduit"));
  private static final List<Id> WATER_ENCHANTS = List.of(Id.minecraft("respiration"), Id.minecraft("depth_strider"),
      Id.minecraft("riptide"), Id.minecraft("loyalty"), Id.minecraft("luck_of_the_sea"), Id.minecraft("lure"));

  private final TableScans scans = new TableScans();
  private final OfferPicks picks = new OfferPicks();

  public DrownedLibrary(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().shelvesPerBlockByLevel, level), 2), 1);
    statLore(v, Format.f(byLevel(getConfig().weightByLevel, level), 1), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareItemEnchantEvent e) {
    PlayerRef player = e.player();
    picks.clear(player);
    dropQuote(player);
    if (getActiveLevel(player) <= 0 || e.offers().isEmpty() || !WATER.equals(e.table().relative(BlockFace.UP).type())) {
      return;
    }
    quote(player, null, e.table().center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PrepareItemEnchantEvent e = context(PrepareItemEnchantEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    int sea = scans.count(e.table(), getConfig().radius, (BlockRef block) -> SEA_BLOCKS.contains(block.type()));
    int shelves = Math.min(getConfig().maximumShelves, (int) Math.floor(sea * byLevel(getConfig().shelvesPerBlockByLevel, use.level())));
    boolean changed = shelves > 0 && EnchantingOffers.boost(e.offers(), shelves);
    List<Id> fits = fits(e.item());
    double lean = 1D - (1D / Math.max(1D, byLevel(getConfig().weightByLevel, use.level())));
    for (int button = 0; button < e.offers().size() && !fits.isEmpty(); button++) {
      EnchantOffer offer = e.offers().get(button);
      if (offer != null && !fits.contains(offer.enchantment()) && ThreadLocalRandom.current().nextDouble() < lean) {
        Id water = fits.get(ThreadLocalRandom.current().nextInt(fits.size()));
        int level = Math.min(offer.level(), AdaptApi.platform().host().registries().enchantmentMaxLevel(water));
        picks.pick(use.player(), button, offer, water, Math.max(1, level));
        changed = true;
      }
    }
    if (!changed) {
      return Outcome.MISSED;
    }
    picks.commit(e);
    List<Vec3> sources = EnchantingCues.realOffers() && shelves > 0
        ? scans.sources(e.table(), getConfig().radius, (BlockRef block) -> SEA_BLOCKS.contains(block.type()), shelves)
        : List.of();
    EnchantingCues.glyphStreams(this, e.table(), sources, "bubble", null, use.player(), (FxEmitter fx) -> fx
        .particle(Particles.BUBBLE, 10, 0, 0.4D, 0, 0.5D, 0.05D));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EnchantItemEvent e) {
    picks.apply(e);
    spendQuote(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    picks.forget(e.player().uuid());
  }

  private static List<Id> fits(ItemRef item) {
    List<Id> fits = new ArrayList<>();
    for (Id enchant : WATER_ENCHANTS) {
      if (AdaptApi.platform().host().items().canEnchant(enchant, item)) {
        fits.add(enchant);
      }
    }
    return fits;
  }

  @ConfigDescription("An enchanting table under water draws power from sea blocks and leans toward water enchantments.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bookshelves each sea block counts as at levels 1, 2 and 3.", impact = "Higher values need fewer sea blocks.")
    double[] shelvesPerBlockByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "How strongly offers lean to water enchantments at levels 1, 2 and 3; 2 means half the offers turn.", impact = "Higher values offer water enchantments more often.")
    double[] weightByLevel = {1.5D, 2D, 3D};
    @ConfigDoc(value = "Most bookshelves sea blocks count as.", impact = "Higher values allow better offers.")
    int maximumShelves = 15;
    @ConfigDoc(value = "Blocks around the table searched for sea blocks.", impact = "Higher values count a wider room.")
    int radius = 3;
  }
}
