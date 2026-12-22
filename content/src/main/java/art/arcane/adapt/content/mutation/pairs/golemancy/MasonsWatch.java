package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectPattern;
import art.arcane.adapt.content.data.Json;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockBurnEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockFadeEvent;
import art.arcane.adapt.platform.event.block.BlockIgniteEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Architect, second ability: mark a build with the Chalk Line and right-click one of your golems with
 * it. The golem records every block you placed in the box and, while you are online, puts back any of them an
 * explosion, fire, lightning or a mob takes out, paid from its home chest and your Deposit Nodes. Changes made by
 * players, including TNT and fire they lit and pistons, update the plan instead.
 */
public final class MasonsWatch extends PairAbility<MasonsWatch.Config> {
  private static final int STORED_BYTES = 8 * 1024 * 1024;
  private final Map<String, MasonSite> sites = new ConcurrentHashMap<>();
  private final Map<String, Double> budgets = new ConcurrentHashMap<>();
  private final List<PlayerFire> fires = new ArrayList<>();
  private final MutationStore.ChunkSlot<List<String>> stored;
  private final MutationStore.PlayerSlot<List<String>> owned;
  private final MasonsWork work;
  private int saveClock;

  public MasonsWatch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_bricks"));
    stored = MutationStore.chunk(this, "sites", DataCodecs.STRING_LIST, STORED_BYTES);
    owned = MutationStore.player(this, "site_index", DataCodecs.STRING_LIST, 4_096);
    work = new MasonsWork(this);
    setInterval(50);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().planCapByLevel, level)), 1);
    statLore(v, Format.f(byLevel(getConfig().sitesByLevel, level)), 2);
    statLore(v, Format.f(byLevel(getConfig().rateByLevel, level), 0), 3);
    statLore(v, Format.f(getConfig().storageRadius, 0), 4);
  }

  @Override
  protected void onRuntimeActivated() {
    for (WorldRef world : AdaptApi.platform().host().worlds()) {
      for (ChunkPos chunk : world.loadedChunks()) {
        load(world, chunk.x(), chunk.z());
      }
    }
  }

  @Override
  public void unregister() {
    for (MasonSite site : List.copyOf(sites.values())) {
      save(site);
    }
    sites.clear();
    super.unregister();
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (MasonSite site : List.copyOf(sites.values())) {
      if (site.queued()) {
        work.tick(site);
      }
    }
    if (++saveClock % Math.max(1, getConfig().saveTicks) == 0) {
      for (MasonSite site : List.copyOf(sites.values())) {
        if (site.dirty()) {
          save(site);
        }
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    ChalkWandItem.WandData wand = ChalkWandItem.read(player.inventory().mainHand());
    if (e.protectionProbe() || (e.hand() != null && e.hand() != Hand.MAIN_HAND) || wand == null
        || !(e.clicked() instanceof MobRef body) || getActiveLevel(player) <= 0) {
      return;
    }
    GolemHandle golem = Golems.of(body).orElse(null);
    if (golem == null || !player.uuid().equals(golem.owner()) || !UseDebounce.mayUse(e)) {
      return;
    }
    UseDebounce.bound(e);
    e.setCancelled(true);
    fire(player, body, body.location(), false, new Mark(golem, wand));
  }

  @Override
  public Outcome run(BlockUse use) {
    Mark mark = context(Mark.class);
    PlayerRef player = use.player();
    WorldRef world = mark == null ? null : mark.golem().entity().world();
    List<ChalkWandItem.Point> corners = mark == null ? List.of() : mark.wand().plan().points();
    if (world == null || corners.size() != 2 || !world.uid().equals(mark.wand().plan().worldId())) {
      return refuse(player, "no_corners");
    }
    ChalkWandItem.Point a = corners.getFirst();
    ChalkWandItem.Point b = corners.get(1);
    int side = Math.min(getConfig().maxSide, MasonSite.maxSide());
    if (Math.abs(a.x() - b.x()) >= side || Math.abs(a.y() - b.y()) >= side || Math.abs(a.z() - b.z()) >= side) {
      return refuse(player, "too_wide", "side", side);
    }
    List<String> index = new ArrayList<>(owned.getOr(player, List::of));
    String replaced = siteOf(index, mark.golem().id());
    if (replaced == null && index.size() >= byLevel(getConfig().sitesByLevel, use.level())) {
      return refuse(player, "too_many", "count", byLevel(getConfig().sitesByLevel, use.level()));
    }
    ArchitectPattern pattern = ArchitectPattern.copy(world, a.x(), a.y(), a.z(), b.x(), b.y(), b.z(),
        (BlockRef block) -> !XpProvenance.isPlayerPlaced(block), (Id type) -> false);
    if (pattern == null) {
      return refuse(player, "nothing_placed");
    }
    int minX = Math.min(a.x(), b.x());
    int minY = Math.min(a.y(), b.y());
    int minZ = Math.min(a.z(), b.z());
    List<ArchitectPattern.Placement> placements = pattern.placements(
        world.blockAt(minX + (pattern.width() / 2), minY, minZ + (pattern.depth() / 2)), 0, false);
    if (placements.size() > byLevel(getConfig().planCapByLevel, use.level())) {
      return refuse(player, "too_big", "count", byLevel(getConfig().planCapByLevel, use.level()));
    }
    if (replaced != null) {
      drop(replaced);
      index.removeIf((String entry) -> entry.startsWith(replaced + "|"));
    }
    MasonSite site = MasonSite.record(player.uuid(), mark.golem().id(), world, a.x(), a.y(), a.z(), b.x(), b.y(),
        b.z(), placements);
    sites.put(site.id, site);
    index.add(site.id + "|" + mark.golem().id());
    owned.set(player, index);
    save(site);
    work.recorded(player, site, mark.golem());
    HudStatus.show(player, TextFormat.GREEN + Text.key(lang("recorded")).with("count", Format.f(site.size())).resolve(player));
    return Outcome.QUIET;
  }

  private Outcome refuse(PlayerRef player, String reason) {
    HudStatus.show(player, TextFormat.YELLOW + Text.key(lang(reason)).resolve(player));
    return Outcome.MISSED;
  }

  private Outcome refuse(PlayerRef player, String reason, String name, int value) {
    HudStatus.show(player, TextFormat.YELLOW + Text.key(lang(reason)).with(name, Format.f(value)).resolve(player));
    return Outcome.MISSED;
  }

  private static @Nullable String siteOf(List<String> index, UUID golem) {
    for (String entry : index) {
      int split = entry.indexOf('|');
      if (split > 0 && entry.substring(split + 1).equals(golem.toString())) {
        return entry.substring(0, split);
      }
    }
    return null;
  }

  // Non-player damage queues the plan cells for the mason.

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityExplodeEvent e) {
    if (e.isCancelled() || sites.isEmpty()) {
      return;
    }
    boolean player = e.entity().responsibleEntity() instanceof PlayerRef || e.entity() instanceof PlayerRef;
    for (BlockRef block : e.blocks()) {
      changed(block, player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockExplodeEvent e) {
    if (e.isCancelled() || sites.isEmpty()) {
      return;
    }
    changed(e.block(), false);
    for (BlockRef block : e.blocks()) {
      changed(block, false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBurnEvent e) {
    if (!e.isCancelled() && !sites.isEmpty()) {
      changed(e.block(), litByPlayer(e.block()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockFadeEvent e) {
    if (!e.isCancelled() && !sites.isEmpty()) {
      changed(e.block(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityChangeBlockEvent e) {
    if (!e.isCancelled() && !sites.isEmpty()) {
      changed(e.block(), e.entity() instanceof PlayerRef);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockIgniteEvent e) {
    if (e.isCancelled() || e.player() == null || sites.isEmpty()) {
      return;
    }
    long now = System.currentTimeMillis();
    synchronized (fires) {
      fires.removeIf((PlayerFire fire) -> fire.until() < now);
      fires.add(new PlayerFire(e.block().world().uid(), e.block().x(), e.block().y(), e.block().z(),
          now + getConfig().playerFireMillis));
    }
  }

  // Player edits change the plan.

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (!e.isCancelled() && !sites.isEmpty()) {
      changed(e.block(), true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (e.isCancelled() || sites.isEmpty()) {
      return;
    }
    BlockRef block = e.block();
    AdaptApi.scheduler().runAt(block.location(), () -> placed(block));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPistonEvent e) {
    if (e.isCancelled() || sites.isEmpty()) {
      return;
    }
    List<BlockRef> moved = List.copyOf(e.blocks());
    for (BlockRef block : moved) {
      changed(block, true);
    }
    AdaptApi.scheduler().runAt(e.piston().location(), () -> {
      for (BlockRef block : moved) {
        placed(block.relative(e.movement()));
      }
    }, 3L);
  }

  /** A plan cell a player removed or changed leaves the plan; anything else queues it for the mason. */
  private void changed(BlockRef block, boolean byPlayer) {
    for (MasonSite site : sites.values()) {
      if (!site.contains(block)) {
        continue;
      }
      if (byPlayer) {
        site.forget(block.x(), block.y(), block.z());
        forgetPartner(site, block);
      } else if (site.queue(block.x(), block.y(), block.z())) {
        budgets.putIfAbsent(site.id, 0D);
      } else {
        queueLowerHalf(site, block);
      }
    }
  }

  /** A block a player placed in a site joins its plan as the state it now holds. */
  private void placed(BlockRef block) {
    for (MasonSite site : sites.values()) {
      if (!site.contains(block) || !XpProvenance.isPlayerPlaced(block)) {
        continue;
      }
      PlayerRef owner = AdaptApi.platform().host().player(site.ownerId());
      int cap = owner == null ? 0 : byLevel(getConfig().planCapByLevel, Math.max(1, getActiveLevel(owner)));
      ArchitectPattern single = ArchitectPattern.copy(block.world(), block.x(), block.y(), block.z(), block.x(), block.y(),
          block.z());
      List<ArchitectPattern.Placement> state = single == null ? List.of() : single.placements(block, 0, false);
      if (state.isEmpty()) {
        site.forget(block.x(), block.y(), block.z());
      } else if (site.planned(block.x(), block.y(), block.z()) != null || site.size() < cap) {
        site.put(block.x(), block.y(), block.z(), state.getFirst().state());
      }
    }
  }

  /** The upper half of a door or the head of a bed is not in the plan; its recorded partner is. */
  private void queueLowerHalf(MasonSite site, BlockRef block) {
    BlockRef below = block.relative(0, -1, 0);
    if (site.contains(below) && site.queue(below.x(), below.y(), below.z())) {
      budgets.putIfAbsent(site.id, 0D);
    }
  }

  private void forgetPartner(MasonSite site, BlockRef block) {
    BlockRef below = block.relative(0, -1, 0);
    if (site.contains(below) && site.planned(below.x(), below.y(), below.z()) != null
        && "lower".equals(site.planned(below.x(), below.y(), below.z()).property("half"))) {
      site.forget(below.x(), below.y(), below.z());
    }
  }

  private boolean litByPlayer(BlockRef block) {
    long now = System.currentTimeMillis();
    double reach = getConfig().playerFireRadius * getConfig().playerFireRadius;
    synchronized (fires) {
      for (PlayerFire fire : fires) {
        double dx = fire.x() - block.x();
        double dy = fire.y() - block.y();
        double dz = fire.z() - block.z();
        if (fire.until() >= now && fire.world().equals(block.world().uid()) && (dx * dx) + (dy * dy) + (dz * dz) <= reach) {
          return true;
        }
      }
    }
    return false;
  }

  // Sites live in the chunk of their low corner and follow it in and out of memory.

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    if (e.phase() == ChunkEvent.Phase.UNLOAD) {
      for (MasonSite site : List.copyOf(sites.values())) {
        if (site.worldId().equals(e.world().uid()) && site.cornerChunkX() == e.chunk().x()
            && site.cornerChunkZ() == e.chunk().z()) {
          save(site);
          sites.remove(site.id);
        }
      }
      return;
    }
    load(e.world(), e.chunk().x(), e.chunk().z());
  }

  private void load(WorldRef world, int chunkX, int chunkZ) {
    List<String> saved = stored.get(world, chunkX, chunkZ);
    if (saved == null) {
      return;
    }
    for (String raw : saved) {
      MasonSite site = Json.read(raw, MasonSite.class);
      if (site != null && site.decode() && !sites.containsKey(site.id)) {
        sites.put(site.id, site);
      }
    }
  }

  void save(MasonSite site) {
    WorldRef world = AdaptApi.platform().host().world(site.worldId());
    if (world == null) {
      return;
    }
    site.encode();
    String raw = Json.write(site);
    List<String> kept = new ArrayList<>();
    List<String> saved = stored.get(world, site.cornerChunkX(), site.cornerChunkZ());
    for (String entry : saved == null ? List.<String>of() : saved) {
      if (!entry.contains("\"id\":\"" + site.id + "\"")) {
        kept.add(entry);
      }
    }
    kept.add(raw);
    stored.set(world, site.cornerChunkX(), site.cornerChunkZ(), kept);
  }

  /** Forgets a site everywhere it is held; a site in an unloaded chunk is dropped when it next loads unclaimed. */
  void drop(String id) {
    MasonSite site = sites.remove(id);
    budgets.remove(id);
    WorldRef world = site == null ? null : AdaptApi.platform().host().world(site.worldId());
    List<String> saved = world == null ? null : stored.get(world, site.cornerChunkX(), site.cornerChunkZ());
    if (saved != null) {
      List<String> kept = new ArrayList<>(saved);
      kept.removeIf((String entry) -> entry.contains("\"id\":\"" + id + "\""));
      stored.set(world, site.cornerChunkX(), site.cornerChunkZ(), kept.isEmpty() ? null : kept);
    }
  }

  /** Whether the site still belongs to its online owner's index; a site the owner replaced or lost is dropped. */
  boolean claimed(MasonSite site, PlayerRef owner) {
    for (String entry : owned.getOr(owner, List::of)) {
      if (entry.startsWith(site.id + "|")) {
        return true;
      }
    }
    drop(site.id);
    return false;
  }

  double budget(MasonSite site, double add, double cap) {
    return budgets.merge(site.id, add, (Double a, Double b) -> Math.min(cap, a + b));
  }

  void spend(MasonSite site, double used) {
    budgets.computeIfPresent(site.id, (String id, Double left) -> left - used);
  }

  String lang(String key) {
    return getLocalizationKey() + "." + key;
  }

  int level(PlayerRef owner) {
    return getActiveLevel(owner);
  }

  private record Mark(GolemHandle golem, ChalkWandItem.WandData wand) {
  }

  private record PlayerFire(UUID world, int x, int y, int z, long until) {
  }

  @ConfigDescription("Mark a build with the Chalk Line and give it to a golem: it puts back the blocks you placed when anything but a player takes them out.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most recorded blocks in one site at levels 1, 2 and 3.", impact = "Higher values guard bigger builds.")
    int[] planCapByLevel = {4_096, 16_384, 65_536};
    @ConfigDoc(value = "Sites you can keep at levels 1, 2 and 3.", impact = "Higher values guard more builds.")
    int[] sitesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks a mason puts back per second at levels 1, 2 and 3.", impact = "Higher values heal faster.")
    double[] rateByLevel = {4D, 8D, 16D};
    @ConfigDoc(value = "Blocks around the site within which your Deposit Nodes pay for repairs.", impact = "Higher values draw on farther storage.")
    double storageRadius = 64D;
    @ConfigDoc(value = "Longest side of a site, in blocks; at most 64.", impact = "Higher values allow wider sites.")
    int maxSide = 64;
    @ConfigDoc(value = "Blocks from a cell the mason must stand within to put it back.", impact = "Higher values let it work from farther away.")
    double masonReach = 32D;
    @ConfigDoc(value = "Blocks around a fire a player lit within which burnt blocks count as their own edit.", impact = "Higher values forgive wider player fires.")
    double playerFireRadius = 8D;
    @ConfigDoc(value = "How long fire a player lit counts as theirs, in milliseconds.", impact = "Higher values cover longer burns.")
    long playerFireMillis = 60_000L;
    @ConfigDoc(value = "Ticks a Deposit Node chunk that did not load at once keeps its short ticket.", impact = "Higher values give slow chunks longer to load.")
    int shortTicketTicks = 40;
    @ConfigDoc(value = "Ticks the recorded outline shows.", impact = "Higher values show it longer.")
    int outlineTicks = 60;
    @ConfigDoc(value = "Ticks between saves of a changed site.", impact = "Lower values save more often.")
    int saveTicks = 100;
    @ConfigDoc(value = "Ticks between two reports of missing blocks.", impact = "Lower values report more often.")
    int reportTicks = 100;
  }
}
