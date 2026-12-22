package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingOffers;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Set;

/** Enchanting leading Herbalism, first ability: flowers, azaleas and spore blossoms by the table count as bookshelves. */
public final class VerdantTable extends PairAbility<VerdantTable.Config> {
  private static final Set<Id> PLANTS = Set.of(
      Id.minecraft("dandelion"), Id.minecraft("poppy"), Id.minecraft("blue_orchid"), Id.minecraft("allium"),
      Id.minecraft("azure_bluet"), Id.minecraft("red_tulip"), Id.minecraft("orange_tulip"), Id.minecraft("white_tulip"),
      Id.minecraft("pink_tulip"), Id.minecraft("oxeye_daisy"), Id.minecraft("cornflower"), Id.minecraft("lily_of_the_valley"),
      Id.minecraft("wither_rose"), Id.minecraft("torchflower"), Id.minecraft("sunflower"), Id.minecraft("lilac"),
      Id.minecraft("rose_bush"), Id.minecraft("peony"), Id.minecraft("pitcher_plant"), Id.minecraft("pink_petals"),
      Id.minecraft("azalea"), Id.minecraft("flowering_azalea"), Id.minecraft("spore_blossom"));

  private final TableScans scans = new TableScans();

  public VerdantTable(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("poppy"));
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
    if (e == null) {
      return Outcome.MISSED;
    }
    int plants = scans.count(e.table(), getConfig().radius, (BlockRef block) -> PLANTS.contains(block.type()));
    int shelves = Math.min(byLevel(getConfig().maximumShelvesByLevel, use.level()), plants / Math.max(1, getConfig().plantsPerShelf));
    if (shelves <= 0 || !EnchantingOffers.boost(e.offers(), shelves)) {
      return Outcome.MISSED;
    }
    EnchantingCues.commit(use.player(), e.offers());
    List<Vec3> sources = EnchantingCues.realOffers()
        ? scans.sources(e.table(), getConfig().radius, (BlockRef block) -> PLANTS.contains(block.type()), shelves)
        : List.of();
    EnchantingCues.glyphStreams(this, e.table(), sources, "pollen", null, use.player(), (FxEmitter fx) -> fx
        .particle(Particles.HAPPY_VILLAGER, 6, 0, 0.4D, 0, 0.6D, 0.02D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Flowers, azaleas and spore blossoms near the enchanting table count as bookshelves.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Plants that make up one bookshelf.", impact = "Lower values need a smaller garden.")
    int plantsPerShelf = 2;
    @ConfigDoc(value = "Most bookshelves the garden counts as at levels 1, 2 and 3.", impact = "Higher values allow better offers.")
    int[] maximumShelvesByLevel = {10, 13, 15};
    @ConfigDoc(value = "Blocks around the table searched for plants.", impact = "Higher values count a wider garden.")
    int radius = 3;
  }
}
