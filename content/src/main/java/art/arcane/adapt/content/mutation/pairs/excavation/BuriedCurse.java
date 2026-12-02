package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.Anchor;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Base64;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Excavation leading Enchanting, third ability: drop a cursed item into a hole you dug and fill it in. After a while
 * it works its way back up with its curses gone, as Curse Cleansing cleans it. A persistent anchor holds the burial
 * where there is one, else the chunk's data does, so it stays buried through crashes and chunk unloads; on a clean
 * stop an unanchored burial in a loaded chunk comes straight back up.
 */
public final class BuriedCurse extends PairAbility<BuriedCurse.Config> {
  private static final Set<Id> CURSES = Set.of(Id.minecraft("binding_curse"), Id.minecraft("vanishing_curse"));
  private static final int HOLES = 8;
  private final Map<UUID, Deque<Hole>> holes = new ConcurrentHashMap<>();
  private static final Id CHANNEL = ExcavationFidelity.cueId("buried_curse");
  private static final char DUE = '@';
  private static final char FIELD = '|';
  private static final DataKey<List<String>> JOURNAL = DataKey.adapt("buried_curse", DataCodecs.STRING_LIST);
  private final Map<String, Buried> buried = new ConcurrentHashMap<>();
  private Subscription returns = Subscription.NONE;

  private record Hole(UUID world, int x, int y, int z, long until) {
  }

  private record Buried(String key, Loc at, ItemRef item, Optional<Anchor> anchor) {
  }

  public BuriedCurse(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().minutesByLevel, level) * 60_000L, 0), 1);
    statLore(v, byLevel(getConfig().itemsByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (Digging.shovelDig(e) && getActiveLevel(e.player()) > 0) {
      Deque<Hole> mine = holes.computeIfAbsent(e.player().uuid(), (UUID id) -> new ConcurrentLinkedDeque<>());
      BlockRef block = e.block();
      mine.addFirst(new Hole(block.world().uid(), block.x(), block.y(), block.z(),
          System.currentTimeMillis() + getConfig().holeMillis));
      while (mine.size() > HOLES) {
        mine.removeLast();
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.block();
    Deque<Hole> mine = holes.get(player.uuid());
    if (mine == null || getActiveLevel(player) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    for (Hole hole : mine) {
      if (hole.until() >= now && hole.world().equals(block.world().uid()) && hole.x() == block.x()
          && hole.z() == block.z() && (hole.y() == block.y() || hole.y() == block.y() - 1)) {
        fire(player, null, block.location(), false, block);
        return;
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    holes.remove(e.player().uuid());
  }

  @Override
  protected void onRuntimeActivated() {
    super.onRuntimeActivated();
    for (WorldRef world : AdaptApi.platform().host().worlds()) {
      for (ChunkPos chunk : world.loadedChunks()) {
        recoverLater(world, chunk.x(), chunk.z());
      }
    }
    AnchorPort port = AnchorPort.current();
    if (!port.available()) {
      return;
    }
    returns = port.onLoad(CHANNEL, this::resume);
    for (Anchor anchor : port.find(CHANNEL)) {
      resume(anchor);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    if (e.phase() == ChunkEvent.Phase.LOAD) {
      recoverLater(e.world(), e.chunk().x(), e.chunk().z());
    }
  }

  @Override
  public void unregister() {
    returns.cancel();
    returns = Subscription.NONE;
    for (Buried item : new ArrayList<>(buried.values())) {
      if (item.anchor().filter(Anchor::active).isPresent()) {
        buried.remove(item.key(), item);
      } else {
        surface(item);
      }
    }
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef filled = context(BlockRef.class);
    if (filled == null) {
      return Outcome.MISSED;
    }
    Box cell = new Box(filled.x(), filled.y() - 1D, filled.z(), filled.x() + 1D, filled.y() + 1D, filled.z() + 1D);
    int limit = byLevel(getConfig().itemsByLevel, use.level());
    int taken = 0;
    long delay = byLevel(getConfig().minutesByLevel, use.level()) * 1200L;
    Loc up = filled.location().add(0.5D, 1.2D, 0.5D);
    for (EntityRef entity : filled.world().entitiesIn(cell, (EntityRef candidate) -> candidate instanceof ItemEntityRef)) {
      if (taken >= limit || !(entity instanceof ItemEntityRef drop) || !cursed(drop.item())
          || !canSnatchItem(use.player(), drop)) {
        continue;
      }
      ItemRef held = drop.item().copy();
      drop.remove();
      String key = drop.uuid().toString() + DUE + (System.currentTimeMillis() + delay * 50L);
      Optional<Anchor> anchor = ExcavationFidelity.anchor(up, "buried_curse", key, "buried_curse", FxArgs.EMPTY, 0,
          held);
      if (anchor.isEmpty()) {
        journal(up, key, held);
      }
      Buried item = new Buried(key, up, held, anchor);
      buried.put(key, item);
      AdaptApi.scheduler().runAt(up, () -> surface(item), delay);
      taken++;
    }
    return taken > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** Takes back a burial whose anchor is loaded again, and surfaces it when it is due. */
  private void resume(Anchor anchor) {
    String key = anchor.key();
    if (!anchor.active() || buried.containsKey(key)) {
      return;
    }
    Optional<ItemRef> held = anchor.item();
    if (held.isEmpty()) {
      anchor.remove();
      return;
    }
    Buried item = new Buried(key, anchor.location(), held.get(), Optional.of(anchor));
    buried.put(key, item);
    long left = Math.max(1L, (due(key) - System.currentTimeMillis()) / 50L);
    AdaptApi.scheduler().runAt(item.at(), () -> surface(item), left);
  }

  private void surface(Buried item) {
    Loc at = item.at();
    boolean journaled = item.anchor().isEmpty();
    boolean kept = journaled || item.anchor().filter(Anchor::active).isPresent();
    if (kept && !at.world().isChunkLoaded(at.blockX() >> 4, at.blockZ() >> 4)) {
      buried.remove(item.key(), item);
      return;
    }
    if (!buried.remove(item.key(), item)) {
      return;
    }
    if (journaled) {
      unjournal(at, item.key());
    }
    ItemRef clean = item.anchor().flatMap(Anchor::item).orElse(item.item()).copy();
    item.anchor().ifPresent(Anchor::remove);
    for (Id curse : CURSES) {
      clean.removeEnchantment(curse);
    }
    at.world().dropItemNaturally(at.position(), clean);
    ExcavationFidelity.cue(this, at, "curse_surface", FxArgs.EMPTY, FxPriority.TRANSITION, FxKind.AESTHETIC, null,
        (FxEmitter fx) -> fx.particle(Particles.ENCHANT, 16, 0, 0.3D, 0, 0.4D, 0.3D));
  }

  /** Writes an unanchored burial into its chunk's data, so a crash or unload cannot lose the item. */
  private static void journal(Loc at, String key, ItemRef item) {
    DataHolder data = at.world().chunkData(at.blockX() >> 4, at.blockZ() >> 4);
    List<String> entries = data.get(JOURNAL);
    List<String> grown = entries == null ? new ArrayList<>() : new ArrayList<>(entries);
    grown.add(key + FIELD + at.x() + FIELD + at.y() + FIELD + at.z() + FIELD
        + Base64.getEncoder().encodeToString(AdaptApi.platform().host().items().serialize(item)));
    data.set(JOURNAL, grown);
  }

  private static void unjournal(Loc at, String key) {
    DataHolder data = at.world().chunkData(at.blockX() >> 4, at.blockZ() >> 4);
    List<String> entries = data.get(JOURNAL);
    if (entries == null) {
      return;
    }
    List<String> kept = new ArrayList<>(entries);
    kept.removeIf((String entry) -> entry.startsWith(key + FIELD));
    if (kept.isEmpty()) {
      data.remove(JOURNAL);
    } else if (kept.size() != entries.size()) {
      data.set(JOURNAL, kept);
    }
  }

  private void recoverLater(WorldRef world, int chunkX, int chunkZ) {
    AdaptApi.scheduler().runAt(new Loc(world, (chunkX << 4) + 8, world.minHeight(), (chunkZ << 4) + 8),
        () -> recover(world, chunkX, chunkZ));
  }

  /** Takes back the unanchored burials a chunk's data still holds, and surfaces each when it is due. */
  private void recover(WorldRef world, int chunkX, int chunkZ) {
    if (!world.isChunkLoaded(chunkX, chunkZ)) {
      return;
    }
    List<String> entries = world.chunkData(chunkX, chunkZ).get(JOURNAL);
    if (entries == null) {
      return;
    }
    for (String entry : entries) {
      String[] fields = entry.split("\\" + FIELD, 5);
      if (fields.length != 5 || buried.containsKey(fields[0])) {
        continue;
      }
      Loc at;
      ItemRef held;
      try {
        at = new Loc(world, Double.parseDouble(fields[1]), Double.parseDouble(fields[2]), Double.parseDouble(fields[3]));
        held = AdaptApi.platform().host().items().deserialize(Base64.getDecoder().decode(fields[4]));
      } catch (RuntimeException unreadable) {
        continue;
      }
      Buried item = new Buried(fields[0], at, held, Optional.empty());
      buried.put(item.key(), item);
      long left = Math.max(1L, (due(item.key()) - System.currentTimeMillis()) / 50L);
      AdaptApi.scheduler().runAt(at, () -> surface(item), left);
    }
  }

  static long due(String key) {
    int split = key.lastIndexOf(DUE);
    if (split < 0) {
      return 0L;
    }
    try {
      return Long.parseLong(key.substring(split + 1));
    } catch (NumberFormatException unreadable) {
      return 0L;
    }
  }

  private static boolean cursed(ItemRef item) {
    for (Id curse : CURSES) {
      if (item.enchantmentLevel(curse) > 0) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("A cursed item buried in a hole you dug comes back up cleansed after a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Minutes an item stays buried at levels 1, 2 and 3.", impact = "Lower values cleanse faster.")
    int[] minutesByLevel = {3, 2, 1};
    @ConfigDoc(value = "Cursed items one filled hole cleanses at levels 1, 2 and 3.", impact = "Higher values cleanse more at once.")
    int[] itemsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Milliseconds a dug hole stays yours to bury in.", impact = "Higher values let you come back later.")
    long holeMillis = 120_000L;
  }
}
