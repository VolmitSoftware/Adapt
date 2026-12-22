package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.OwnedPlacements;
import art.arcane.adapt.content.adaptation.enchanting.EnchantRolls;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingOffers;
import art.arcane.adapt.content.mutation.pairs.Enclosures;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Enchanting, first ability: an enchanting table inside a closed room whose walls hold enough
 * bookshelves you placed enchants at full power, and every enchant taken there gains extra enchantments that fit the item.
 */
public final class GrandLibrary extends PairAbility<GrandLibrary.Config> {
  private static final Id BOOKSHELF = Id.minecraft("bookshelf");
  private static final Id CHISELED = Id.minecraft("chiseled_bookshelf");
  private static final int FULL_POWER_SHELVES = 15;
  private static final int TABLE_POWER = 30;
  private static final int MAX_CUE_SHELVES = 48;
  private static final BlockFace[] SEEDS = {BlockFace.UP, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
  private final Map<String, Library> libraries = new ConcurrentHashMap<>();

  public GrandLibrary(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chiseled_bookshelf"));
  }

  /** A table's room: its bounds and the bookshelf cells closing it, or a failed check kept until {@code retryAt}. */
  private record Library(@Nullable Box bounds, List<BlockRef> shelves, long retryAt,
                         @Nullable CompletableFuture<Enclosures.Room> pending) {
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    libraries.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().shelvesByLevel, level), 1);
    statLore(v, byLevel(getConfig().extraByLevel, level), 2);
    statLore(v, byLevel(getConfig().minExtraLevelByLevel, level), 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemEnchantEvent e) {
    PlayerRef player = e.player();
    dropQuote(player);
    int level = getActiveLevel(player);
    if (level > 0 && shelves(player, e.table()) >= byLevel(getConfig().shelvesByLevel, level)) {
      quote(player, null, e.table().center(), false, e);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EnchantItemEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    dropQuote(player);
    if (!e.isCancelled() && level > 0 && !e.enchantsToAdd().isEmpty()
        && shelves(player, e.table()) >= byLevel(getConfig().shelvesByLevel, level)) {
      fire(player, null, e.table().center(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PrepareItemEnchantEvent prepare = context(PrepareItemEnchantEvent.class);
    if (prepare != null) {
      int missing = FULL_POWER_SHELVES - prepare.bonus();
      if (missing > 0) {
        EnchantingOffers.boost(prepare.offers(), missing);
      }
      return Outcome.QUIET;
    }
    EnchantItemEvent e = context(EnchantItemEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    Map<Id, Integer> present = new LinkedHashMap<>(e.item().enchantments());
    present.putAll(e.item().storedEnchantments());
    present.putAll(e.enchantsToAdd());
    Map<Id, Integer> extra = EnchantRolls.compatibleExtra(e.item(), present, byLevel(getConfig().extraByLevel, use.level()),
        TABLE_POWER, byLevel(getConfig().minExtraLevelByLevel, use.level()));
    int added = 0;
    for (Map.Entry<Id, Integer> entry : extra.entrySet()) {
      if (!present.containsKey(entry.getKey())) {
        e.enchantsToAdd().put(entry.getKey(), entry.getValue());
        added++;
      }
    }
    if (added == 0) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int shown = added;
    addStat(player, "architect.grand-library.extra-enchantments", added);
    Library library = libraries.get(key(e.table()));
    Box bounds = library == null ? null : library.bounds();
    double radius = bounds == null ? 2D : Math.max(bounds.widthX(), bounds.widthZ()) / 2D;
    int shelves = library == null ? 0 : Math.min(MAX_CUE_SHELVES, library.shelves().size());
    BlockRef table = e.table();
    cue(table.center(), new FxCue(ArchitectDeclarations.Cues.GRAND_LIBRARY, FxArgs.builder().integer("shelves", shelves)
            .number("radius", radius).integer("extras", added).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.ENCHANT, 6 + (3 * shown), 0.6D)
            .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.7F, 1.0F));
    return Outcome.QUIET;
  }

  /** Shelves the player placed that close the table's room: plain bookshelves, and chiseled ones holding a book. */
  int shelves(PlayerRef player, BlockRef table) {
    Library library = library(player, table);
    if (library == null || library.bounds() == null) {
      return 0;
    }
    int count = 0;
    for (BlockRef shelf : library.shelves()) {
      OwnedPlacements.Mark mark = OwnedPlacements.at(shelf);
      if (mark != null && mark.owner().equals(player.uuid()) && stocked(shelf)) {
        count++;
      }
    }
    return count;
  }

  private static boolean stocked(BlockRef shelf) {
    if (BOOKSHELF.equals(shelf.type())) {
      return true;
    }
    if (!CHISELED.equals(shelf.type())) {
      return false;
    }
    for (Map.Entry<String, String> property : shelf.state().properties().entrySet()) {
      if (property.getKey().endsWith("_occupied") && "true".equals(property.getValue())) {
        return true;
      }
    }
    return false;
  }

  /** The table's cached room, starting the room check when there is none; null while a check is still running. */
  private @Nullable Library library(PlayerRef player, BlockRef table) {
    String key = key(table);
    long now = AdaptApi.clock().millis();
    Library cached = libraries.get(key);
    if (cached != null && cached.pending() != null) {
      if (!cached.pending().isDone()) {
        return null;
      }
      cached = settle(key, cached.pending().getNow(null), now);
    }
    if (cached != null && (cached.bounds() != null || cached.retryAt() > now)) {
      return cached;
    }
    BlockRef seed = seed(table);
    if (seed == null) {
      return remember(key, new Library(null, List.of(), now + getConfig().retryMillis, null));
    }
    Enclosures.Rules rules = new Enclosures.Rules(getConfig().maxRoomCells, getConfig().fillCellsPerTick, true);
    CompletableFuture<Enclosures.Room> fill = Enclosures.find(player, seed, rules);
    if (fill.isDone()) {
      return settle(key, fill.getNow(null), now);
    }
    libraries.put(key, new Library(null, List.of(), 0L, fill));
    return null;
  }

  private Library settle(String key, Enclosures.Room room, long now) {
    if (room == null) {
      return remember(key, new Library(null, List.of(), now + getConfig().retryMillis, null));
    }
    List<BlockRef> shelves = new ArrayList<>();
    for (BlockRef block : room.shell()) {
      if (BOOKSHELF.equals(block.type()) || CHISELED.equals(block.type())) {
        shelves.add(block);
      }
    }
    return remember(key, new Library(room.bounds(), List.copyOf(shelves), 0L, null));
  }

  private Library remember(String key, Library library) {
    libraries.put(key, library);
    return library;
  }

  private static @Nullable BlockRef seed(BlockRef table) {
    for (BlockFace face : SEEDS) {
      BlockRef next = table.relative(face);
      if (next.isPassable() && !next.isLiquid()) {
        return next;
      }
    }
    return null;
  }

  private static String key(BlockRef block) {
    return block.world().uid() + ";" + block.x() + ";" + block.y() + ";" + block.z();
  }

  /** Any change to a block on or inside a cached room drops that room, so the next enchant checks it again. */
  private void changed(BlockRef block) {
    if (libraries.isEmpty()) {
      return;
    }
    String world = block.world().uid().toString();
    double x = block.x() + 0.5D;
    double y = block.y() + 0.5D;
    double z = block.z() + 0.5D;
    libraries.entrySet().removeIf((Map.Entry<String, Library> entry) -> {
      Box bounds = entry.getValue().bounds();
      return entry.getKey().startsWith(world) && (bounds == null
          ? entry.getValue().pending() == null : bounds.expand(1D).contains(new Vec3(x, y, z)));
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (!e.isCancelled()) {
      changed(e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (!e.isCancelled()) {
      changed(e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityExplodeEvent e) {
    if (!e.isCancelled()) {
      e.blocks().forEach(this::changed);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockExplodeEvent e) {
    if (!e.isCancelled()) {
      e.blocks().forEach(this::changed);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPistonEvent e) {
    if (!e.isCancelled()) {
      e.blocks().forEach(this::changed);
    }
  }

  @ConfigDescription("An enchanting table in a library you built enchants at full power and adds extra enchantments that fit the item.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bookshelves you placed that the table's room must hold at levels 1, 2 and 3; a chiseled bookshelf counts while it holds a book.", impact = "Lower values let smaller libraries qualify.")
    int[] shelvesByLevel = {24, 32, 48};
    @ConfigDoc(value = "Extra enchantments added to every enchant at levels 1, 2 and 3.", impact = "Higher values finish gear at the table.")
    int[] extraByLevel = {1, 1, 2};
    @ConfigDoc(value = "Lowest level of an extra enchantment that has more than one level, at levels 1, 2 and 3.", impact = "Higher values make extras stronger.")
    int[] minExtraLevelByLevel = {1, 1, 2};
    @ConfigDoc(value = "Largest room, in open cells, the library check accepts.", impact = "Higher values accept bigger halls but cost more per check.")
    int maxRoomCells = 32_768;
    @ConfigDoc(value = "Open cells the room check explores per tick.", impact = "Higher values finish the check sooner but cost more per tick.")
    int fillCellsPerTick = 4096;
    @ConfigDoc(value = "Milliseconds before a table that is not in a closed room is checked again.", impact = "Lower values notice a finished room sooner.")
    long retryMillis = 5_000L;
  }
}
