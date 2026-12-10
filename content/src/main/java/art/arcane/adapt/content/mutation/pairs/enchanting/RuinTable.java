package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.OfferPicks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.inventory.EnchantOffer;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Enchanting leading Discovery, first ability: an enchanting table near a generated structure can offer that
 * structure's treasure enchantment.
 */
public final class RuinTable extends PairAbility<RuinTable.Config> {
  private static final Id TREASURE_ICON = Id.minecraft("filled_map");
  private static final Map<Id, Id> TREASURES = Map.of(
      Id.minecraft("ancient_city"), Id.minecraft("swift_sneak"),
      Id.minecraft("bastion_remnant"), Id.minecraft("soul_speed"),
      Id.minecraft("igloo"), Id.minecraft("frost_walker"),
      Id.minecraft("stronghold"), Id.minecraft("mending"));
  private static final long CACHE_MILLIS = 60_000L;
  private static final int CACHE_LIMIT = 512;

  private final Map<String, Nearby> nearby = new ConcurrentHashMap<>();
  private final OfferPicks picks = new OfferPicks();

  public RuinTable(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cracked_stone_bricks"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareItemEnchantEvent e) {
    PlayerRef player = e.player();
    picks.clear(player);
    dropQuote(player);
    if (getActiveLevel(player) <= 0 || treasure(e.table()) == null) {
      return;
    }
    quote(player, null, e.table().center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PrepareItemEnchantEvent e = context(PrepareItemEnchantEvent.class);
    Id treasure = e == null ? null : treasure(e.table());
    if (treasure == null) {
      return Outcome.MISSED;
    }
    List<EnchantOffer> offers = e.offers();
    boolean offered = false;
    for (int button = 0; button < offers.size(); button++) {
      EnchantOffer offer = offers.get(button);
      if (offer != null && ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().chanceByLevel, use.level())) {
        picks.pick(use.player(), button, offer, treasure, 1);
        offered = true;
      }
    }
    if (offered) {
      picks.commit(e, TREASURE_ICON);
      EnchantingCues.play(this, use.center(), EnchantingDeclarations.CUE_RUIN_OFFER, FxArgs.EMPTY, FxPriority.AMBIENT, use.player(),
          (FxEmitter fx) -> fx
              .particle(Particles.ENCHANT, 10, 0, 0.4D, 0, 0.5D, 0.05D));
    }
    return offered ? Outcome.INSTANT : Outcome.MISSED;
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

  /** The treasure enchantment of the nearest structure within range of the table, cached a minute per table. */
  private @Nullable Id treasure(BlockRef table) {
    String key = table.world().name() + ':' + table.x() + ':' + table.y() + ':' + table.z();
    long now = System.currentTimeMillis();
    Nearby cached = nearby.get(key);
    if (cached != null && cached.until() > now) {
      return cached.treasure();
    }
    if (nearby.size() > CACHE_LIMIT) {
      nearby.clear();
    }
    Id found = scan(table.world(), table.x(), table.y(), table.z(), getConfig().range);
    nearby.put(key, new Nearby(found, now + CACHE_MILLIS));
    return found;
  }

  private static @Nullable Id scan(WorldRef world, int x, int y, int z, double range) {
    int chunks = (int) Math.ceil(range / 16D);
    int cx = x >> 4;
    int cz = z >> 4;
    for (int dx = -chunks; dx <= chunks; dx++) {
      for (int dz = -chunks; dz <= chunks; dz++) {
        if (!world.isChunkLoaded(cx + dx, cz + dz)) {
          continue;
        }
        for (GeneratedStructure structure : world.structuresAt(cx + dx, cz + dz)) {
          Id treasure = TREASURES.get(structure.structure());
          if (treasure != null && structure.bounds().expand(range).contains(new Vec3(x + 0.5D, y + 0.5D, z + 0.5D))) {
            return treasure;
          }
        }
      }
    }
    return null;
  }

  private record Nearby(@Nullable Id treasure, long until) {
  }

  @ConfigDescription("An enchanting table near a generated structure can offer that structure's treasure enchantment.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from a structure the table may stand.", impact = "Higher values count structures farther away.")
    double range = 32D;
    @ConfigDoc(value = "Chance each offer turns into the treasure enchantment at levels 1, 2 and 3.", impact = "Higher values offer treasure more often.")
    double[] chanceByLevel = {0.1D, 0.2D, 0.3D};
  }
}
