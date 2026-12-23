package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectScaffolder;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosRewind;
import art.arcane.adapt.content.adaptation.chronos.ChronosSoundFX;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ChronosDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Architect, first ability: the clock gesture marks a build site, and the same gesture inside it later
 * puts every block back as it was. What the owner placed since comes home as items; what went missing is rebuilt from
 * their inventory and carried containers.
 */
public final class RestorePoint extends PairAbility<RestorePoint.Config> {
  static final Id CUE = Id.adapt("chronos/restore_point");
  private static final Id CLOCK = Id.minecraft("clock");
  private static final Id AIR = Id.minecraft("air");
  private static final int MARK_TICKS = 60;

  private final MutationStore.PlayerSlot<long[]> header;
  private final MutationStore.PlayerSlot<List<String>> palette;
  private final MutationStore.PlayerSlot<int[]> runs;
  private final MutationStore.PlayerSlot<long[]> placed;
  private final Map<UUID, RestoreSite> sites = new ConcurrentHashMap<>();
  private final Map<UUID, Long> markedAt = new ConcurrentHashMap<>();
  private Subscription triggerHook = Subscription.NONE;
  private Subscription batchHook = Subscription.NONE;

  public RestorePoint(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lodestone"));
    header = MutationStore.player(this, "site", DataCodecs.LONG_ARRAY, 64);
    palette = MutationStore.player(this, "palette", DataCodecs.STRING_LIST, 1 << 20);
    runs = MutationStore.player(this, "runs", DataCodecs.INT_ARRAY, 1 << 20);
    placed = MutationStore.player(this, "placed", DataCodecs.LONG_ARRAY, 1 << 20);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().sizeByLevel, level)), 1);
    statLore(v, Format.duration(keepMillis(level), 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    triggerHook = ChronosRewind.PRESSES.takeover(this, this::triggered);
    batchHook = BuildBatches.onPlaced(this::batchPlaced);
  }

  @Override
  public void unregister() {
    triggerHook.cancel();
    batchHook.cancel();
    sites.clear();
    markedAt.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (BindingRoute.vanilla(player, ChronosDeclarations.TRIGGER) && triggered(player)) {
      e.setCancelled(true);
    }
  }

  private boolean triggered(PlayerRef player) {
    if (!player.isSneaking() || !CLOCK.equals(player.inventory().mainHand().type()) || getActiveLevel(player) <= 0) {
      return false;
    }
    if (!fire(player, null, player.location(), false)) {
      ChronosSoundFX.playClockReject(this, player);
    }
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    List<BlockRef> sight = player.lastTwoTargetBlocks(getConfig().aimReach);
    BlockRef target = sight.isEmpty() ? null : sight.getLast();
    if (target == null || target.isAir()) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().millis();
    RestoreSite site = site(player);
    if (site != null && site.contains(target)) {
      return site.done() && restore(player, site) ? Outcome.QUIET : Outcome.MISSED;
    }
    long last = markedAt.getOrDefault(player.uuid(), site == null ? Long.MIN_VALUE : site.takenAt);
    if (last != Long.MIN_VALUE && now - last < getConfig().markCooldownMillis) {
      return Outcome.MISSED;
    }
    mark(player, target, use.level(), now);
    return Outcome.QUIET;
  }

  private void mark(PlayerRef player, BlockRef target, int level, long now) {
    WorldRef world = target.world();
    int size = Math.max(1, byLevel(getConfig().sizeByLevel, level));
    int half = size / 2;
    int minY = Math.max(world.minHeight(), Math.min(world.maxHeight() - size, target.y() - half));
    RestoreSite site = new RestoreSite(world.uid(), target.x() - half, minY, target.z() - half, size, now,
        now + keepMillis(level));
    sites.put(player.uuid(), site);
    markedAt.put(player.uuid(), now);
    header.set(player, site.header());
    palette.clear(player);
    runs.clear(player);
    placed.clear(player);
    capture(player, site, world);
    HudStatus.cooldown(player, this, getConfig().markCooldownMillis);
    Loc minimum = new Loc(world, site.minX, site.minY, site.minZ);
    if (!ChronosFidelity.box(player, "restore_point", minimum, new Vec3(size, size, size), SkillMaterial.CHRONOS_BRASS,
        MARK_TICKS)) {
      outline(player, minimum, size);
    }
    Fx.sound(this, player, target.center(), Sounds.BLOCK_LEVER_CLICK, 0.5F, 1.2F, FxKind.AESTHETIC);
  }

  /** The cube's twelve edges in brass dust, for the owner alone, where marks do not draw. */
  private void outline(PlayerRef player, Loc minimum, int size) {
    for (int edge = 0; edge < 12; edge++) {
      int axis = edge / 4;
      int a = (edge & 1) * size;
      int b = ((edge >> 1) & 1) * size;
      Vec3 from = switch (axis) {
        case 0 -> new Vec3(0D, a, b);
        case 1 -> new Vec3(a, 0D, b);
        default -> new Vec3(a, b, 0D);
      };
      Vec3 to = from.add(axis == 0 ? size : 0D, axis == 1 ? size : 0D, axis == 2 ? size : 0D);
      Loc start = minimum.add(from.x(), from.y(), from.z());
      Fx.now(this, start, FxPriority.TRANSITION, FxKind.FUNCTIONAL, player).only(player)
          .line(Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.6F), minimum.x() + to.x(), minimum.y() + to.y(),
              minimum.z() + to.z(), size * 2);
    }
  }

  /** Reads the cube a slice a tick on the site's own region, then keeps it in the player's data. */
  private void capture(PlayerRef player, RestoreSite site, WorldRef world) {
    if (sites.get(player.uuid()) != site) {
      return;
    }
    site.capture(world, getConfig().captureBlocksPerTick);
    if (site.done()) {
      palette.set(player, List.copyOf(site.palette));
      runs.set(player, site.runs());
      return;
    }
    Loc origin = new Loc(world, site.minX, site.minY, site.minZ);
    if (!AdaptApi.scheduler().runAt(origin, () -> capture(player, site, world), 1)) {
      sites.remove(player.uuid(), site);
    }
  }

  private boolean restore(PlayerRef player, RestoreSite site) {
    if (BuildBatches.isRunning(player)) {
      return false;
    }
    WorldRef world = player.world();
    if (!site.world.equals(world.uid())) {
      return false;
    }
    ArchitectScaffolder scaffolder = ArchitectBuilds.find(ArchitectScaffolder.ID, ArchitectScaffolder.class);
    List<BlockRef> removals = new ArrayList<>();
    for (Map.Entry<Long, Long> entry : site.placed.entrySet()) {
      BlockPos pos = BlockPos.fromLong(entry.getKey());
      BlockRef block = world.blockAt(pos);
      String was = site.stateAt(site.index(pos.x(), pos.y(), pos.z()));
      if (!block.isAir() && RestoreSite.typeHash(block.type()) == entry.getValue() && was != null
          && !was.equals(block.state().asString()) && changeable(block, scaffolder)
          && canBlockBreak(player, block.location())) {
        removals.add(block);
      }
    }
    Set<Long> cleared = new HashSet<>();
    for (BlockRef block : removals) {
      cleared.add(block.pos().asLong());
    }
    List<Integer> missing = new ArrayList<>();
    for (int index = 0; index < site.cells.length; index++) {
      String was = site.stateAt(index);
      if (was == null || "minecraft:air".equals(was) || untouched(was)) {
        continue;
      }
      BlockPos pos = site.pos(index);
      BlockRef block = world.blockAt(pos);
      if ((block.isAir() || cleared.contains(pos.asLong())) && changeable(block, scaffolder)) {
        missing.add(index);
      }
    }
    sites.remove(player.uuid());
    header.clear(player);
    palette.clear(player);
    runs.clear(player);
    placed.clear(player);
    if (removals.isEmpty() && missing.isEmpty()) {
      return false;
    }
    removals.sort(Comparator.comparingInt(BlockRef::y));
    int pace = Math.max(1, getConfig().restoreBlocksPerTick);
    int ticks = (removals.size() + missing.size()) / pace + 2;
    Loc floor = new Loc(world, site.minX + (site.size / 2D), site.minY, site.minZ + (site.size / 2D));
    cue(floor, new FxCue(CUE, FxArgs.builder().number("size", site.size).number("ticks", ticks).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter plain) -> plain
            .dustRing(SkillMaterial.CHRONOS_BRASS, site.size / 2D, 24, 1F)
            .particle(ChronosCues.fallingSand(), 12, 0D, 1D, 0D, site.size / 3D, 0D));
    ChronosCues.packCard(this, floor.add(0D, 0.05D, 0D), player, PackLook.TIME_DIAL, SkillMaterial.CHRONOS_BRASS,
        Math.min(4D, site.size / 4D), Quat.IDENTITY, ticks);
    remove(player, site, world, removals, 0, missing, new int[1]);
    return true;
  }

  /** Takes back a slice of the owner's own blocks each tick, bottom first, each returning its item. */
  private void remove(PlayerRef player, RestoreSite site, WorldRef world, List<BlockRef> removals, int from,
                      List<Integer> missing, int[] returned) {
    int end = Math.min(removals.size(), from + Math.max(1, getConfig().restoreBlocksPerTick));
    for (int i = from; i < end; i++) {
      BlockRef block = removals.get(i);
      BlockStateRef state = block.state();
      Id item = state.placementItem();
      if (block.isAir() || item == null) {
        continue;
      }
      block.setType(AIR, false);
      BuildPayment.give(player, List.of(AdaptApi.platform().host().items().create(item, 1)));
      dust(player, block, state, i);
      returned[0]++;
    }
    if (end < removals.size()) {
      AdaptApi.scheduler().runAt(new Loc(world, site.minX, site.minY, site.minZ),
          () -> remove(player, site, world, removals, end, missing, returned), 1);
      return;
    }
    rebuild(player, site, world, missing, returned[0]);
  }

  /** Places what went missing, paid up front so a block nobody can pay for is skipped instead of ending the run. */
  private void rebuild(PlayerRef player, RestoreSite site, WorldRef world, List<Integer> missing, int returned) {
    PrepaidSupply prepaid = new PrepaidSupply(new ArchitectSupplyPayment(player,
        ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class)));
    BuildBatch.Builder batch = BuildBatch.of(this, player).pace(Math.max(1, getConfig().restoreBlocksPerTick))
        .payFrom(prepaid);
    int unpaid = 0;
    int planned = 0;
    for (int index : missing) {
      BlockStateRef state = RestoreSite.decode(site.stateAt(index));
      Id item = state == null ? null : state.placementItem();
      BlockRef block = world.blockAt(site.pos(index));
      if (item == null || !block.isAir()) {
        continue;
      }
      if (!prepaid.prepay(AdaptApi.platform().host().items().create(item, 1))) {
        unpaid++;
        continue;
      }
      batch.place(block, state, AdaptApi.platform().host().items().create(item, 1));
      planned++;
    }
    int skippedForItems = unpaid;
    Loc floor = new Loc(world, site.minX + (site.size / 2D), site.minY, site.minZ + (site.size / 2D));
    batch.onDone((BuildResult result) -> {
      prepaid.refund();
      for (int i = 0; i < result.blocks().size(); i++) {
        dust(player, result.blocks().get(i), result.blocks().get(i).state(), i + returned);
      }
      finish(player, floor, result.placed(), returned, skippedForItems + result.skipped());
    });
    if (planned == 0 || !BuildBatches.start(batch.build())) {
      prepaid.refund();
      finish(player, floor, 0, returned, skippedForItems);
    }
  }

  private void finish(PlayerRef player, Loc floor, int placedBack, int returned, int skipped) {
    Fx.now(this, floor, FxPriority.GAMEPLAY, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_BELL_USE, 0.8F, 1.1F);
    addStat(player, "chronos.restore-point.blocks", placedBack + returned);
    HudStatus.show(player, TextFormat.AQUA + Text.key("adapt.mutated.signature.chronos.architect.first.restored")
        .withMarkup("placed", String.valueOf(placedBack)).withMarkup("returned", String.valueOf(returned))
        .withMarkup("skipped", String.valueOf(skipped)).resolve());
  }

  /** The block's own break dust rising where it changed, and a soft chime every so many blocks. */
  private void dust(PlayerRef player, BlockRef block, BlockStateRef state, int order) {
    FxEmitter fx = Fx.now(this, block.center(), FxPriority.TRAIL, FxKind.AESTHETIC, player);
    if (!state.isAir()) {
      fx.particle(Particles.blockCrack(state), 4, 0D, 0.3D, 0D, 0.25D, 0.02D);
    }
    if (order % Math.max(1, getConfig().chimeEvery) == 0) {
      fx.sound(Sounds.BLOCK_NOTE_BLOCK_CHIME, 0.3F, 0.9F + ((order / getConfig().chimeEvery) % 5) * 0.1F);
    }
  }

  /** Not a container, sign, banner, spawner, bed, door, liquid or fire; not a held, lent or live scaffold cell. */
  private static boolean changeable(BlockRef block, @Nullable ArchitectScaffolder scaffolder) {
    return !TemporaryBlocks.isHeld(block) && (scaffolder == null || !scaffolder.isScaffold(block))
        && block.blockEntityData() == null && block.container() == null && !block.isLiquid()
        && !untouched(block.type().toString());
  }

  private static boolean untouched(String state) {
    String path = state.contains("[") ? state.substring(0, state.indexOf('[')) : state;
    return path.endsWith("_bed") || path.endsWith("_door") || path.contains("sign") || path.contains("banner")
        || path.contains("spawner") || path.endsWith("fire") || path.endsWith(":water") || path.endsWith(":lava")
        || path.contains("chest") || path.contains("shulker_box") || path.contains("barrel");
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    if (!e.canBuild() || getActiveLevel(player) <= 0) {
      return;
    }
    record(player, List.of(e.block()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    for (Map.Entry<UUID, RestoreSite> entry : sites.entrySet()) {
      RestoreSite site = entry.getValue();
      if (site.contains(e.block()) && site.forget(e.block())) {
        PlayerRef owner = AdaptApi.platform().host().player(entry.getKey());
        if (owner != null) {
          placed.set(owner, site.placedArray());
        }
      }
    }
  }

  /** A batch the owner paid for from their own supplies; restorations, lent and container-paid batches are not. */
  private void batchPlaced(BuildBatch batch, BuildResult result) {
    PlayerRef player = batch.player();
    if (batch.paid() && (batch.payment().isEmpty() || batch.payment().get() instanceof ArchitectSupplyPayment)
        && batch.owner() != this && getActiveLevel(player) > 0) {
      record(player, result.blocks());
    }
  }

  private void record(PlayerRef player, List<BlockRef> blocks) {
    RestoreSite site = site(player);
    if (site == null) {
      return;
    }
    ArchitectScaffolder scaffolder = ArchitectBuilds.find(ArchitectScaffolder.ID, ArchitectScaffolder.class);
    boolean changed = false;
    for (BlockRef block : blocks) {
      if (site.contains(block) && !block.isAir() && changeable(block, scaffolder)) {
        site.record(block, getConfig().placedCap);
        changed = true;
      }
    }
    if (changed) {
      placed.set(player, site.placedArray());
    }
  }

  /** The player's live mark, read back from their data after a relog; null once it ran out. */
  private @Nullable RestoreSite site(PlayerRef player) {
    RestoreSite site = sites.get(player.uuid());
    if (site == null) {
      site = RestoreSite.read(header.get(player), palette.get(player), runs.get(player), placed.get(player));
      if (site != null) {
        sites.put(player.uuid(), site);
      }
    }
    if (site != null && !site.live(AdaptApi.clock().millis())) {
      sites.remove(player.uuid(), site);
      header.clear(player);
      palette.clear(player);
      runs.clear(player);
      placed.clear(player);
      return null;
    }
    return site;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    RestoreSite site = sites.get(e.player().uuid());
    if (site != null && site.done()) {
      sites.remove(e.player().uuid(), site);
    }
  }

  private long keepMillis(int level) {
    return (long) (byLevel(getConfig().keepMinutesByLevel, level) * 60_000D);
  }

  @ConfigDescription("Mark a build site with the clock gesture, then put every block in it back as it was.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Side of the marked cube at levels 1, 2 and 3, in blocks.", impact = "Higher values cover larger sites but take longer to read.")
    int[] sizeByLevel = {16, 24, 32};
    @ConfigDoc(value = "How long a mark lasts at levels 1, 2 and 3, in minutes.", impact = "Higher values keep a site restorable longer.")
    double[] keepMinutesByLevel = {30D, 60D, 120D};
    @ConfigDoc(value = "Time between two marks, in milliseconds.", impact = "Lower values let a site be marked again sooner.")
    long markCooldownMillis = 60_000L;
    @ConfigDoc(value = "Cells of the cube read per tick while a mark is taken.", impact = "Higher values finish a mark sooner but cost more per tick.")
    int captureBlocksPerTick = 4096;
    @ConfigDoc(value = "Blocks a restore changes per tick, before the server-wide build cap.", impact = "Higher values finish a restore sooner but cost more per tick.")
    int restoreBlocksPerTick = 64;
    @ConfigDoc(value = "Most placements a mark remembers.", impact = "Higher values cover busier sites at a memory cost.")
    int placedCap = 32_768;
    @ConfigDoc(value = "How far away the looked-at block may be, in blocks.", impact = "Higher values mark and restore from farther away.")
    int aimReach = 8;
    @ConfigDoc(value = "A soft chime sounds every this many changed blocks.", impact = "Lower values chime more often.")
    int chimeEvery = 16;
  }
}
