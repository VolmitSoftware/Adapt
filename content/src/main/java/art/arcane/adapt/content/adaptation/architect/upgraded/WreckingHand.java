package art.arcane.adapt.content.adaptation.architect.upgraded;

import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.item.ChalkWandItem.Point;
import art.arcane.adapt.content.item.ChalkWandItem.WandData;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.MasonsTemplate;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.api.world.GrownLedger;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockChange;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;


/**
 * Mason's Eraser, Silk-Touch Glass and Smart Shape fused: erase your placements, pick up glass by hand and rotate
 * blocks by punching, undo your last fills, stamps and wand faces, and swap a guide or a build for another block.
 */
public class WreckingHand extends SkillUpgrade<WreckingHand.Config> {
  public static final Id ID = Id.adapt("architect/upgrade/wrecking_hand");
  public static final Id PALETTE_COST = Id.minecraft("bone_meal");
  private static final Id AIR = Id.minecraft("air");
  private static final int MAX_SITES = 5;
  private static final List<PaletteHook> PALETTES = new CopyOnWriteArrayList<>();
  private static final Map<UUID, Id> CHOSEN = new ConcurrentHashMap<>();
  private final Map<UUID, Deque<Site>> sites = playerState();
  private final Map<UUID, Deque<Change>> changes = playerState();
  private final Map<UUID, Map<Id, Long>> journaledAt = playerState();
  private Subscription placedHook = Subscription.NONE;

  public WreckingHand() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("iron_pickaxe"));
    declareOvercharge();
  }

  @Override
  public void addStats(int level, StatLines v) {
    grantedLore(v, level);
    statLore(v, TextFormat.GREEN, "", Format.duration(getUndoWindowMillis(level), 0), 2);
    statLore(v, TextFormat.GREEN, "", getUndoBatches(level), 3);
    statLore(v, TextFormat.GREEN, "", getReplaceBlocks(level), 4);
  }

  /** The registered Wrecking Hand, or null. */
  public static @Nullable WreckingHand find() {
    return ArchitectBuilds.find(ID, WreckingHand.class);
  }

  @Override
  protected void onRuntimeActivated() {
    placedHook = BuildBatches.onPlaced((BuildBatch batch, BuildResult result) -> {
      if (batch.keep() > 0) {
        journaledAt.computeIfAbsent(batch.player().uuid(), (UUID ignored) -> new ConcurrentHashMap<>())
            .put(batch.owner().getId(), System.currentTimeMillis());
      }
    });
  }

  @Override
  public void unregister() {
    placedHook.cancel();
    placedHook = Subscription.NONE;
    super.unregister();
  }

  /** How many undoable builds a new build of this player's keeps: Wrecking Hand's count, or one without it. */
  public static int kept(PlayerRef player) {
    WreckingHand hand = find();
    int level = hand == null ? 0 : hand.ownerEffectLevel(player.uuid());
    return level > 0 ? hand.getUndoBatches(level) : 1;
  }

  /** Remembers the blocks a build of this player's laid, so the replace brush can find them again. */
  public static void site(PlayerRef player, Collection<BlockRef> blocks) {
    WreckingHand hand = find();
    if (hand == null || blocks.isEmpty() || hand.getLevel(player) <= 0) {
      return;
    }
    Set<Point> points = new HashSet<>(blocks.size());
    for (BlockRef block : blocks) {
      points.add(new Point(block.x(), block.y(), block.z()));
    }
    Deque<Site> recent = hand.sites.computeIfAbsent(player.uuid(), (UUID ignored) -> new ArrayDeque<>());
    synchronized (recent) {
      recent.addFirst(new Site(blocks.iterator().next().world().uid(), Set.copyOf(points)));
      while (recent.size() > MAX_SITES) {
        recent.removeLast();
      }
    }
  }

  /** Drops undone blocks from the player's sites, so the replace brush never reaches what stands there later. */
  public void forget(PlayerRef player, Collection<BlockRef> blocks) {
    Deque<Site> recent = sites.get(player.uuid());
    if (recent == null || blocks.isEmpty()) {
      return;
    }
    UUID world = blocks.iterator().next().world().uid();
    Set<Point> undone = new HashSet<>(blocks.size());
    for (BlockRef block : blocks) {
      undone.add(new Point(block.x(), block.y(), block.z()));
    }
    synchronized (recent) {
      List<Site> kept = new ArrayList<>(recent.size());
      for (Site site : recent) {
        if (!site.world().equals(world)) {
          kept.add(site);
          continue;
        }
        Set<Point> left = new HashSet<>(site.points());
        left.removeAll(undone);
        if (!left.isEmpty()) {
          kept.add(new Site(site.world(), Set.copyOf(left)));
        }
      }
      recent.clear();
      recent.addAll(kept);
    }
  }

  /**
   * Undoes the player's newest build made by one of {@code owners} inside the undo window, returning exactly what each
   * still-standing block cost. Tells the player when there is nothing to undo; false without Wrecking Hand.
   */
  public boolean undo(PlayerRef player, Set<Id> owners) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return false;
    }
    if (BuildBatches.isRunning(player)) {
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.upgrade.architect.master_builder.busy").resolve());
      return true;
    }
    long window = getUndoWindowMillis(level);
    Change own = newest(player, owners, window);
    if (own != null && own.at() >= lastJournaled(player, owners)) {
      take(player, own);
      revert(player, own);
      if (own.withBatch()) {
        batchUndo(player, owners, window);
      }
      return true;
    }
    if (batchUndo(player, owners, window)) {
      return true;
    }
    if (own != null) {
      take(player, own);
      revert(player, own);
      return true;
    }
    HudStatus.show(player, TextFormat.GRAY + Text.key("adapt.upgrade.architect.wrecking_hand.nothing_to_undo").resolve());
    return true;
  }

  private boolean batchUndo(PlayerRef player, Set<Id> owners, long window) {
    return BuildBatches.undo(player, owners, window, getConfig().blocksPerTick, 0L,
        (BuildResult result) -> {
          forget(player, result.blocks());
          undone(player, result.undone());
        });
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (e.hand() != Hand.MAIN_HAND || !(!BindingRoute.vanilla(e.player(), ArchitectDeclarations.BIND_WRECKING) ? BindingRoute.down(e.player(), ArchitectDeclarations.BIND_WRECKING) : e.player().isSneaking())) {
      return;
    }
    PlayerRef player = e.player();
    if (e.action() == InteractAction.RIGHT_CLICK_AIR) {
      Set<Id> owners = undoOwners(player);
      if (owners != null && getActiveLevel(player) > 0) {
        e.setUseItem(UseResult.DENY);
        undo(player, owners);
      }
      return;
    }
    if (e.action() != InteractAction.LEFT_CLICK_BLOCK || e.clickedBlock() == null || getActiveLevel(player) <= 0) {
      return;
    }
    MasonsTemplate template = MasonsTemplate.find();
    BlockStateRef state = ArchitectBuilds.placedState(player.inventory().offHand());
    PaletteHook palette = state == null ? chosenPalette(player) : null;
    if (template == null || (state == null && palette == null) || template.is(player.inventory().mainHand())
        || !template.armsReplace(player)) {
      return;
    }
    e.setCancelled(true);
    if (palette != null) {
      paint(player, e.clickedBlock(), palette);
      return;
    }
    replace(player, e.clickedBlock(), state, player.inventory().offHand().copyWithAmount(1));
  }

  /** The builds a sneak-right-click into the air with the held item undoes: chalk fills with a chalk wand, wand faces with a block. */
  private static @Nullable Set<Id> undoOwners(PlayerRef player) {
    ItemRef main = player.inventory().mainHand();
    if (ChalkWandItem.read(main) != null) {
      return ArchitectBuilds.placedState(player.inventory().offHand()) == null ? Set.of(MasterBuilder.ID, ArchitectChalkLine.ID) : null;
    }
    if (ArchitectBuilds.placedState(main) == null) {
      return null;
    }
    return ChalkWandItem.read(player.inventory().offHand()) == null
        ? Set.of(ArchitectPlacement.ID) : Set.of(ArchitectChalkLine.ID);
  }

  /**
   * Swaps the blocks of the build or chalk guide the clicked block belongs to for {@code state}: each old block is a
   * real break with the held tool, then the new one is placed and paid. Only blocks the held tool gets drops from,
   * never containers, spawners or other players' placements.
   */
  void replace(PlayerRef player, BlockRef clicked, BlockStateRef state, ItemRef unit) {
    int level = getActiveLevel(player);
    if (BuildBatches.isRunning(player)) {
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.upgrade.architect.master_builder.busy").resolve());
      return;
    }
    Area area = area(player, clicked);
    List<BlockRef> targets = area == null ? List.of() : targets(player, clicked.world(), area.points(), area.own(), state);
    if (targets.isEmpty()) {
      HudStatus.show(player, TextFormat.GRAY + Text.key("adapt.upgrade.architect.wrecking_hand.nothing_to_replace").resolve());
      return;
    }
    int allowed = (int) Math.round(getReplaceBlocks(level) * overcharge(player));
    List<BlockRef> swapped = targets.subList(0, Math.min(allowed, targets.size()));
    BuildBatch.Builder batch = BuildBatch.of(this, player)
        .limit(swapped.size() * 2)
        .pace(getConfig().blocksPerTick)
        .payFrom(new ArchitectSupplyPayment(player, ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class)))
        .undoable(kept(player))
        .onDone((BuildResult result) -> {
          HudStatus.show(player, ArchitectBuilds.report(result));
          site(player, result.blocks());
        });
    for (BlockRef target : swapped) {
      batch.breakWith(target, getConfig().durabilityPerBlock, target::isPreferredTool);
      batch.place(target, state, unit);
    }
    if (BuildBatches.start(batch.build())) {
      cue(player, MutationCue.WORK);
    }
  }

  /** The blocks a replace or palette stroke from {@code clicked} reaches: the player's build it belongs to, else the chalk guide. */
  private @Nullable Area area(PlayerRef player, BlockRef clicked) {
    Point at = new Point(clicked.x(), clicked.y(), clicked.z());
    Set<Point> own = siteOf(player, clicked.world().uid(), at);
    if (own != null) {
      return new Area(own, true);
    }
    List<Point> guide = guideOf(player);
    return guide.contains(at) ? new Area(guide, false) : null;
  }

  /**
   * Adds a living palette to the replace brush. A player who chose it with {@link #choosePalette} and arms the
   * template for replace paints the build or guide they click: each block the palette transforms is changed in place,
   * a few a tick, through the break and place checks, paid up front in {@link #PALETTE_COST} by
   * {@link PaletteHook#cost}, and journaled so an undo puts the originals back and returns the payment.
   */
  public static Subscription palette(PaletteHook hook) {
    PALETTES.add(hook);
    return () -> {
      PALETTES.remove(hook);
      CHOSEN.values().removeIf((Id chosen) -> chosen.equals(hook.id()));
    };
  }

  /** The registered palettes, in registration order, for a palette menu. */
  public static List<PaletteHook> palettes() {
    return List.copyOf(PALETTES);
  }

  /** Picks the palette the player's replace brush paints with, or with null goes back to the off-hand block; false for an unknown palette. */
  public static boolean choosePalette(PlayerRef player, @Nullable Id palette) {
    if (palette == null) {
      CHOSEN.remove(player.uuid());
      return true;
    }
    for (PaletteHook hook : PALETTES) {
      if (hook.id().equals(palette)) {
        CHOSEN.put(player.uuid(), palette);
        return true;
      }
    }
    return false;
  }

  /** The palette the player chose, or null when they paint with the off-hand block. */
  public static @Nullable PaletteHook chosenPalette(PlayerRef player) {
    Id chosen = CHOSEN.get(player.uuid());
    if (chosen == null) {
      return null;
    }
    for (PaletteHook hook : PALETTES) {
      if (hook.id().equals(chosen)) {
        return hook;
      }
    }
    return null;
  }

  /** Paints the clicked build or guide with {@code hook}; false when nothing changed hands. */
  boolean paint(PlayerRef player, BlockRef clicked, PaletteHook hook) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return false;
    }
    if (BuildBatches.isRunning(player)) {
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.upgrade.architect.master_builder.busy").resolve());
      return false;
    }
    Area area = area(player, clicked);
    int allowed = (int) Math.round(getReplaceBlocks(level) * overcharge(player));
    WorldRef world = clicked.world();
    long seed = ThreadLocalRandom.current().nextLong();
    Map<BlockRef, BlockChange> planned = new LinkedHashMap<>();
    for (Point point : area == null ? List.<Point>of() : area.points()) {
      if (planned.size() >= allowed) {
        break;
      }
      if (!loaded(world, point.x(), point.y(), point.z())) {
        continue;
      }
      BlockRef block = world.blockAt(point.x(), point.y(), point.z());
      BlockChange change = (!area.own() && XpProvenance.isPlayerPlaced(block)) ? null : hook.transform(player, block, seed);
      if (change == null || !near(block, change.block()) || planned.containsKey(change.block())
          || !loaded(world, change.block().x(), change.block().y(), change.block().z())) {
        continue;
      }
      planned.put(change.block(), change);
    }
    if (planned.isEmpty()) {
      HudStatus.show(player, TextFormat.GRAY + Text.key("adapt.upgrade.architect.wrecking_hand.nothing_to_replace").resolve());
      return false;
    }
    int cost = Math.max(0, hook.cost(player, planned.size()));
    List<ItemRef> paid = pay(player, cost);
    if (paid == null) {
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.tool.architect.masons_template.short").withMarkup("items", cost + " " + PALETTE_COST.path().replace('_', ' ')).resolve());
      return false;
    }
    List<Cell> cells = new ArrayList<>(planned.size());
    int pace = Math.max(1, getConfig().blocksPerTick);
    int index = 0;
    for (BlockChange change : planned.values()) {
      BlockRef block = change.block();
      BlockStateRef before = block.state();
      cells.add(new Cell(block, change.state(), before, false, List.of()));
      AdaptApi.scheduler().runAt(block.location(), () -> apply(player, block, before, change.state()), 1L + (index++ / pace));
    }
    journal(player, new Change(ID, System.currentTimeMillis(), cells, paid, false));
    cue(player, MutationCue.WORK);
    return true;
  }

  /** Takes {@code count} of {@link #PALETTE_COST} from the player, all or nothing; null when they carry too few. */
  private static @Nullable List<ItemRef> pay(PlayerRef player, int count) {
    if (count == 0) {
      return List.of();
    }
    ItemRef unit = AdaptApi.platform().host().items().create(PALETTE_COST, 1);
    int carried = 0;
    for (ItemRef held : player.inventory().contents()) {
      carried += held != null && held.isSimilar(unit) ? held.amount() : 0;
    }
    if (carried < count) {
      return null;
    }
    BuildPayment payment = BuildPayment.player(player);
    List<ItemRef> paid = new ArrayList<>(count);
    for (int taken = 0; taken < count; taken++) {
      ItemRef item = payment.take(unit);
      if (item == null) {
        BuildPayment.give(player, paid);
        return null;
      }
      paid.add(item);
    }
    return paid;
  }

  private void apply(PlayerRef player, BlockRef block, BlockStateRef before, BlockStateRef after) {
    if (!player.isOnline() || !same(block.state(), before) || !canBlockBreak(player, block.location())
        || !canBlockPlace(player, block.location()) || !ProtectionProbes.attemptBlockPlaceProbe(player, block)) {
      return;
    }
    block.setState(after, true);
    XpProvenance.recordPlacement(block, player);
  }

  /**
   * Adds an erase to the player's Wrecking Hand undo history: undone by an undo of {@code owner} (such as
   * {@link ArchitectChalkLine#ID} for a chalk wand undo), it puts each erased state back into its still empty spot
   * through the place checks, paying one of the block's own item from the inventory; a spot whose item is missing stays
   * empty. False without Wrecking Hand or with nothing erased.
   */
  public static boolean record(PlayerRef player, Id owner, Map<BlockRef, BlockStateRef> erased) {
    WreckingHand hand = find();
    if (hand == null || erased.isEmpty() || hand.getLevel(player) <= 0) {
      return false;
    }
    List<Cell> cells = new ArrayList<>(erased.size());
    for (Map.Entry<BlockRef, BlockStateRef> entry : erased.entrySet()) {
      cells.add(new Cell(entry.getKey(), null, entry.getValue(), true, List.of()));
    }
    hand.journal(player, new Change(owner, System.currentTimeMillis(), cells, List.of(), false));
    return true;
  }

  /**
   * Adds a finished fill to the player's undo history: each change names a block and the state an undo of
   * {@code owner} puts back, such as the lava a Cooling Field fill turned to stone. The undo changes only blocks that
   * still hold what they hold now, through the break and place checks, at no cost. Ignored without Wrecking Hand.
   */
  public void recordUndo(PlayerRef player, List<BlockChange> changes, Id owner) {
    if (changes.isEmpty() || getLevel(player) <= 0) {
      return;
    }
    List<Cell> cells = new ArrayList<>(changes.size());
    for (BlockChange change : changes) {
      cells.add(new Cell(change.block(), change.block().state(), change.state(), false, List.of()));
    }
    journal(player, new Change(owner, System.currentTimeMillis(), cells, List.of(), false));
  }

  /** Keeps a change for the player's undo, newest first, as many as their build history keeps. */
  void journal(PlayerRef player, Change change) {
    Deque<Change> kept = changes.computeIfAbsent(player.uuid(), (UUID ignored) -> new ArrayDeque<>());
    synchronized (kept) {
      kept.addFirst(change);
      int most = kept(player);
      while (kept.size() > most) {
        kept.removeLast();
      }
    }
  }

  /** How many journaled changes of the player's an undo can still take. */
  int journaled(PlayerRef player) {
    Deque<Change> kept = changes.get(player.uuid());
    if (kept == null) {
      return 0;
    }
    synchronized (kept) {
      return kept.size();
    }
  }

  private @Nullable Change newest(PlayerRef player, Set<Id> owners, long window) {
    Deque<Change> kept = changes.get(player.uuid());
    if (kept == null) {
      return null;
    }
    long oldest = System.currentTimeMillis() - window;
    synchronized (kept) {
      for (Change change : kept) {
        if (change.at() >= oldest && owners.contains(change.owner())) {
          return change;
        }
      }
    }
    return null;
  }

  private void take(PlayerRef player, Change change) {
    Deque<Change> kept = changes.get(player.uuid());
    if (kept != null) {
      synchronized (kept) {
        kept.remove(change);
      }
    }
  }

  private long lastJournaled(PlayerRef player, Set<Id> owners) {
    Map<Id, Long> times = journaledAt.get(player.uuid());
    long last = 0L;
    if (times != null) {
      for (Id owner : owners) {
        last = Math.max(last, times.getOrDefault(owner, 0L));
      }
    }
    return last;
  }

  /** Puts a journaled change back a few blocks a tick, newest block first, and returns what it was paid. */
  private void revert(PlayerRef player, Change change) {
    int pace = Math.max(1, getConfig().blocksPerTick);
    AtomicInteger done = new AtomicInteger();
    List<Cell> cells = new ArrayList<>(change.cells());
    Collections.reverse(cells);
    long last = 1L;
    for (int index = 0; index < cells.size(); index++) {
      Cell cell = cells.get(index);
      long delay = 1L + (index / pace);
      last = delay;
      AdaptApi.scheduler().runAt(cell.block().location(), () -> {
        if (restore(player, cell)) {
          done.incrementAndGet();
        }
      }, delay);
    }
    if (!change.refund().isEmpty()) {
      BuildPayment.give(player, change.refund());
    }
    AdaptApi.scheduler().runAt(player.location(), () -> undone(player, done.get()), last + 1L);
  }

  /** Puts one journaled block back; false when its spot changed since or the player may not build there. */
  boolean restore(PlayerRef player, Cell cell) {
    BlockRef block = cell.block();
    if (!player.isOnline() || !loaded(block.world(), block.x(), block.y(), block.z())) {
      return false;
    }
    if (cell.expect() == null ? !(block.isAir() || block.isReplaceable()) : !same(block.state(), cell.expect())) {
      return false;
    }
    if (!canBlockBreak(player, block.location()) || !canBlockPlace(player, block.location())
        || !ProtectionProbes.attemptBlockPlaceProbe(player, block)) {
      return false;
    }
    BlockStateRef restore = cell.restore();
    if (restore == null) {
      GrownLedger.forget(block);
      block.setType(AIR, true);
      XpProvenance.forgetPlacement(block);
    } else {
      if (cell.fromInventory()) {
        Id item = restore.placementItem();
        if (item == null || BuildPayment.player(player).take(AdaptApi.platform().host().items().create(item, 1)) == null) {
          return false;
        }
      }
      block.setState(restore, true);
      if (cell.fromInventory()) {
        XpProvenance.recordPlacement(block, player);
      }
    }
    if (!cell.refund().isEmpty()) {
      BuildPayment.give(player, cell.refund());
    }
    return true;
  }

  private void undone(PlayerRef player, int blocks) {
    cue(player.location().add(0, 1, 0), new FxCue(ArchitectDeclarations.Cues.UNDO,
            FxArgs.builder().integer("blocks", blocks).build()), FxPriority.TRANSITION, FxKind.AESTHETIC,
        player, (FxEmitter fallback) -> {
        });
    HudStatus.show(player, TextFormat.AQUA + Text.key("adapt.upgrade.architect.wrecking_hand.undone").withMarkup("count", String.valueOf(blocks)).resolve());
    cue(player, MutationCue.WORK);
  }

  private static boolean same(BlockStateRef first, BlockStateRef second) {
    return first.type().equals(second.type()) && first.properties().equals(second.properties());
  }

  private static boolean near(BlockRef source, BlockRef changed) {
    return source.world().equals(changed.world()) && Math.abs(source.x() - changed.x()) <= 1
        && Math.abs(source.y() - changed.y()) <= 1 && Math.abs(source.z() - changed.z()) <= 1;
  }

  private static boolean loaded(WorldRef world, int x, int y, int z) {
    return y >= world.minHeight() && y < world.maxHeight() && world.isChunkLoaded(x >> 4, z >> 4);
  }

  private List<BlockRef> targets(PlayerRef player, WorldRef world, Collection<Point> area, boolean ownBuild,
                                 BlockStateRef state) {
    ItemRef tool = player.inventory().mainHand();
    List<BlockRef> targets = new ArrayList<>();
    for (Point point : area) {
      if (point.y() < world.minHeight() || point.y() >= world.maxHeight()
          || !world.isChunkLoaded(point.x() >> 4, point.z() >> 4)) {
        continue;
      }
      BlockRef block = world.blockAt(point.x(), point.y(), point.z());
      if (block.isAir() || block.isLiquid() || block.isReplaceable() || block.type().equals(state.type())
          || block.hardness() < 0F || block.container() != null || isKeptBlock(block.type())
          || !block.isPreferredTool(tool) || (!ownBuild && XpProvenance.isPlayerPlaced(block))
          || !canBlockBreak(player, block.location())) {
        continue;
      }
      targets.add(block);
    }
    return targets;
  }

  private static boolean isKeptBlock(Id type) {
    String path = type.path();
    return path.equals("spawner") || path.equals("trial_spawner") || path.endsWith("_sign") || path.endsWith("_banner")
        || path.equals("bedrock") || path.contains("command_block") || path.equals("structure_block")
        || path.equals("jigsaw") || path.equals("end_portal_frame") || path.equals("reinforced_deepslate");
  }

  private @Nullable Set<Point> siteOf(PlayerRef player, UUID world, Point at) {
    Deque<Site> recent = sites.get(player.uuid());
    if (recent == null) {
      return null;
    }
    synchronized (recent) {
      for (Site site : recent) {
        if (site.world().equals(world) && site.points().contains(at)) {
          return site.points();
        }
      }
    }
    return null;
  }

  private static List<Point> guideOf(PlayerRef player) {
    WandData wand = ArchitectChalkLine.plannedWand(player);
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    return wand == null || chalk == null ? List.of() : chalk.guide(player, wand);
  }

  long getUndoWindowMillis(int level) {
    return (long) (getConfig().undoWindowSeconds * Math.pow(2D, Math.max(0, level - 1)) * 1000D);
  }

  int getUndoBatches(int level) {
    return Math.max(1, getConfig().undoBuildsAtFirstLevel + ((level - 1) * getConfig().undoBuildsPerLevel));
  }

  int getReplaceBlocks(int level) {
    return Math.max(1, switch (Math.max(1, Math.min(3, level))) {
      case 1 -> getConfig().replaceBlocksLevel1;
      case 2 -> getConfig().replaceBlocksLevel2;
      default -> getConfig().replaceBlocksLevel3;
    });
  }

  private record Site(UUID world, Set<Point> points) {
  }

  private record Area(Collection<Point> points, boolean own) {
  }

  /**
   * A block an undo puts back: {@code expect} is the state the spot must still hold (null: an empty spot),
   * {@code restore} what goes back (null: air), {@code fromInventory} whether it costs one of its own item, and
   * {@code refund} what the player gets back for it.
   */
  record Cell(BlockRef block, @Nullable BlockStateRef expect, @Nullable BlockStateRef restore, boolean fromInventory,
              List<ItemRef> refund) {
  }

  /**
   * A journaled change of the player's, undone by an undo of {@code owner}; {@code refund} is returned once on undo,
   * and {@code withBatch} also undoes the player's newest journaled batch of the same owners.
   */
  record Change(Id owner, long at, List<Cell> cells, List<ItemRef> refund, boolean withBatch) {
  }

  /** A living palette for the replace brush. */
  public interface PaletteHook {
    /** The palette's id, as a menu and {@link #choosePalette} name it. */
    Id id();

    /**
     * The change this palette makes for {@code block}, at it or a block next to it, or null to leave it;
     * {@code noiseSeed} is the same for one stroke, so patterns follow noise rather than a grid.
     */
    @Nullable BlockChange transform(PlayerRef player, BlockRef block, long noiseSeed);

    /** How many {@link #PALETTE_COST} a stroke changing {@code changed} blocks costs. */
    int cost(PlayerRef player, int changed);
  }

  @ConfigDescription("Erase, pick up and rotate your placements, undo your last builds, and replace a guide or build with another block.")
  public static class Config extends SkillUpgrade.ToolConfig {
    @ConfigDoc(value = "Seconds after a build during which you can undo it at level 1; the window doubles each level.", impact = "Higher values let you undo older builds.")
    double undoWindowSeconds = 60;
    @ConfigDoc(value = "Builds you can undo, newest first, at level 1.", impact = "Higher values let you step further back.")
    int undoBuildsAtFirstLevel = 1;
    @ConfigDoc(value = "Undoable builds added per level after the first.", impact = "Higher values reward higher levels more.")
    int undoBuildsPerLevel = 2;
    @ConfigDoc(value = "Blocks one replace swaps at level 1.", impact = "Higher values swap larger areas at once.")
    int replaceBlocksLevel1 = 64;
    @ConfigDoc(value = "Blocks one replace swaps at level 2.", impact = "Higher values swap larger areas at once.")
    int replaceBlocksLevel2 = 160;
    @ConfigDoc(value = "Blocks one replace swaps at level 3.", impact = "Higher values swap larger areas at once.")
    int replaceBlocksLevel3 = 320;
    @ConfigDoc(value = "Durability a replace takes from the held tool per block it breaks.", impact = "Higher values wear tools faster.")
    int durabilityPerBlock = 1;
    @ConfigDoc(value = "Blocks an undo or replace changes per tick, before the server-wide cap.", impact = "Higher values finish sooner but cost more per tick.")
    int blocksPerTick = 8;
  }
}
