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
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Enchanting leading Nether, first ability: nether bricks and blackstone around your enchanting table power it like
 * bookshelves, and a table powered that way leans its offers toward fire enchantments.
 */
public final class BlackstoneLibrary extends PairAbility<BlackstoneLibrary.Config> {
  private static final Set<Id> NETHER_STONE = Set.of(Id.minecraft("nether_bricks"), Id.minecraft("red_nether_bricks"),
      Id.minecraft("cracked_nether_bricks"), Id.minecraft("chiseled_nether_bricks"), Id.minecraft("blackstone"),
      Id.minecraft("polished_blackstone"), Id.minecraft("polished_blackstone_bricks"), Id.minecraft("chiseled_polished_blackstone"),
      Id.minecraft("cracked_polished_blackstone_bricks"), Id.minecraft("gilded_blackstone"));
  private static final List<Id> FIRE = List.of(Id.minecraft("fire_aspect"), Id.minecraft("flame"), Id.minecraft("fire_protection"));

  private final TableScans scans = new TableScans();
  private final OfferPicks picks = new OfferPicks();

  public BlackstoneLibrary(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("polished_blackstone_bricks"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().leanByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().pastCapByLevel, level), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareItemEnchantEvent e) {
    PlayerRef player = e.player();
    picks.clear(player);
    dropQuote(player);
    if (getActiveLevel(player) <= 0 || e.offers().isEmpty()) {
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
    int stone = scans.count(e.table(), getConfig().radius, (BlockRef block) -> NETHER_STONE.contains(block.type()));
    int shelves = Math.min(getConfig().maximumShelves, stone / Math.max(1, getConfig().blocksPerShelf));
    if (shelves <= 0) {
      return Outcome.MISSED;
    }
    EnchantingOffers.boost(e.offers(), shelves);
    List<Id> fits = fits(e.item());
    int pastCap = byLevel(getConfig().pastCapByLevel, use.level());
    for (int button = 0; button < e.offers().size() && !fits.isEmpty(); button++) {
      EnchantOffer offer = e.offers().get(button);
      if (offer != null && ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().leanByLevel, use.level())) {
        Id fire = fits.get(ThreadLocalRandom.current().nextInt(fits.size()));
        int max = AdaptApi.platform().host().registries().enchantmentMaxLevel(fire);
        int level = Math.min(max + pastCap, Math.max(1, offer.level() + (offer.level() >= max ? pastCap : 0)));
        picks.pick(use.player(), button, offer, fire, level);
      }
    }
    picks.commit(e);
    List<Vec3> sources = EnchantingCues.realOffers()
        ? scans.sources(e.table(), getConfig().radius, (BlockRef block) -> NETHER_STONE.contains(block.type()), shelves)
        : List.of();
    EnchantingCues.glyphStreams(this, e.table(), sources, "ember", null, use.player(), (FxEmitter fx) -> fx
        .particle(Particles.FLAME, 8, 0, 0.4D, 0, 0.4D, 0.02D));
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
    for (Id enchant : FIRE) {
      if (AdaptApi.platform().host().items().canEnchant(enchant, item)) {
        fits.add(enchant);
      }
    }
    return fits;
  }

  @ConfigDescription("Nether bricks and blackstone power your enchanting table and lean its offers toward fire.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Nether stone blocks that make up one bookshelf.", impact = "Lower values need fewer blocks.")
    int blocksPerShelf = 1;
    @ConfigDoc(value = "Most bookshelves nether stone counts as.", impact = "Higher values allow better offers.")
    int maximumShelves = 15;
    @ConfigDoc(value = "Chance each offer turns into a fire enchantment at levels 1, 2 and 3.", impact = "Higher values offer fire more often.")
    double[] leanByLevel = {0.4D, 0.65D, 0.85D};
    @ConfigDoc(value = "Levels past the usual maximum a fire offer may reach at levels 1, 2 and 3.", impact = "Higher values allow stronger fire enchantments.")
    int[] pastCapByLevel = {0, 0, 1};
    @ConfigDoc(value = "Blocks around the table searched for nether stone.", impact = "Higher values count a wider room.")
    int radius = 3;
  }
}
