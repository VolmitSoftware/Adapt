package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Blocking leading Architect, first ability: swap hands with the shield raised and a curved parapet with an arrow slit
 * rises in front of you from the building block you carry most of. It stands for two minutes, until you swap again, or
 * until you walk away, and then every block still standing folds back into your inventory.
 */
public final class Redoubt extends PairAbility<Redoubt.Config> {
  private static final long MILLIS_PER_TICK = 50L;
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "blocking-architect-redoubt");
  private final BlockLedger ledger = new BlockLedger(this);
  private final Map<UUID, Stand> stands = playerState();

  public Redoubt(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brick_wall"));
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    for (Stand stand : List.copyOf(stands.values())) {
      fold(AdaptApi.platform().host().player(stand.owner), stand, true);
    }
    stands.clear();
    terrain.stop();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().widthByLevel, level), 0), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
    statLore(v, Format.duration(getConfig().durationMillis, 0), 3);
  }

  /** The swap key with the shield raised builds, or folds the parapet; the swap itself never happens. */
  @Handle(priority = EventPriority.HIGH)
  public void swap(PlayerSwapHandItemsEvent e) {
    PlayerRef p = e.player();
    if (e.isCancelled() || getActiveLevel(p) <= 0 || !usable() || !p.isBlocking() || !BlockingShields.held(this, p)) {
      return;
    }
    e.setCancelled(true);
    Stand stand = stands.get(p.uuid());
    if (stand != null && stand.origin.world().uid().equals(p.world().uid())
        && stand.origin.position().distance(p.location().position()) <= getConfig().refoldDistance) {
      fold(p, stand, true);
      return;
    }
    if (!readyToFire(p)) {
      return;
    }
    if (stand != null) {
      fold(p, stand, true);
    }
    fire(p, null, p.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Id type = BlockLedger.pick(p);
    if (type == null) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    List<List<BlockRef>> columns = plan(p, use.level());
    if (columns.isEmpty()) {
      return Outcome.MISSED;
    }
    Stand stand = new Stand(p.uuid(), type, p.location(), AdaptApi.clock().tick());
    stands.put(p.uuid(), stand);
    stand.task = AdaptApi.scheduler().repeatEntity(p, () -> watch(p, stand), c.watchTicks, c.watchTicks, stand::stop);
    for (int index = 0; index < columns.size(); index++) {
      List<BlockRef> cells = columns.get(index);
      boolean first = index == 0;
      long delay = (long) index * c.buildTicks / columns.size();
      if (delay <= 0L) {
        lay(p, stand, cells, first);
      } else {
        AdaptApi.scheduler().runEntity(p, () -> lay(p, stand, cells, first), delay);
      }
    }
    HudStatus.cooldown(p, this, cooldownMillis(use.level()));
    return Outcome.INSTANT;
  }

  /** The open cells of the arc, column by column left to right, minus the arrow slit and every spot the player may not build. */
  private List<List<BlockRef>> plan(PlayerRef p, int level) {
    Config c = getConfig();
    int slitRow = p.eyeLocation().blockY() - p.location().blockY();
    List<List<BlockRef>> columns = new ArrayList<>();
    for (WallMoves.ArcColumn column : WallMoves.arc(p, byLevel(c.widthByLevel, level), c.height, c.ahead)) {
      List<BlockRef> open = new ArrayList<>(column.cells().size());
      for (int row = 0; row < column.cells().size(); row++) {
        BlockRef cell = column.cells().get(row);
        boolean slit = column.offset() == 0 && row == slitRow;
        if (!slit && (cell.isAir() || cell.isReplaceable()) && canBlockPlace(p, cell.location())) {
          open.add(cell);
        }
      }
      if (!open.isEmpty()) {
        columns.add(open);
      }
    }
    return columns;
  }

  private void lay(PlayerRef p, Stand stand, List<BlockRef> cells, boolean first) {
    if (stand.done || stands.get(stand.owner) != stand || !p.isValid() || p.isDead()) {
      return;
    }
    int fits = Math.min(cells.size(), BlockLedger.carried(p, stand.type));
    if (fits <= 0) {
      return;
    }
    BlockStateRef state = AdaptApi.platform().host().items().blockState(stand.type);
    List<TemporaryTerrain.BlockChange> changes = new ArrayList<>(fits);
    for (BlockRef cell : cells.subList(0, fits)) {
      changes.add(new TemporaryTerrain.BlockChange(cell, state));
    }
    TemporaryTerrain.Rules rules = new TemporaryTerrain.Rules(false, true, 1, true, true,
        (BlockRef broken) -> ledger.lose(p, stand.type, 1));
    TemporaryTerrain.Lease lease = terrain.place(p, changes, stand.lifeTicks(getConfig()), rules);
    if (lease == null) {
      return;
    }
    int placed = lease.cells().size();
    if (placed <= 0 || !ledger.take(p, stand.type, placed)) {
      lease.release();
      return;
    }
    stand.leases.add(lease);
    Loc foot = cells.get(0).center();
    GuardFx.cue(this, foot, BlockingDeclarations.CUE_REDOUBT, FxArgs.builder().id("block", stand.type)
            .integer("rows", getConfig().height).flag("first", first).build(),
        FxPriority.COMBAT, p, (FxEmitter fx) -> {
          fx.dustBurst(SkillMaterial.ARCHITECT_CHALK, 3, 0.3D, 0.6F).sound(Sounds.BLOCK_STONE_PLACE, first ? 0.8F : 0.4F, 0.9F);
          if (first) {
            fx.sound(Sounds.ITEM_SHIELD_BLOCK, 0.5F, 1.2F);
          }
        });
  }

  private void watch(PlayerRef p, Stand stand) {
    if (stands.get(stand.owner) != stand) {
      stand.stop();
      return;
    }
    Config c = getConfig();
    boolean away = !p.world().uid().equals(stand.origin.world().uid())
        || stand.origin.position().distance(p.location().position()) > c.returnDistance;
    boolean old = (AdaptApi.clock().tick() - stand.builtAt) * MILLIS_PER_TICK >= c.durationMillis;
    if (!p.isValid() || p.isDead() || away || old) {
      fold(p, stand, true);
    }
  }

  /** A player who leaves keeps their blocks owed: the ledger pays them when they rejoin. */
  @Handle(priority = EventPriority.MONITOR)
  public void left(PlayerQuitEvent e) {
    Stand stand = stands.get(e.player().uuid());
    if (stand != null) {
      fold(e.player(), stand, false);
    }
  }

  /** Blocks a crash or a quit left owed come back once, when the player is on and has no parapet up. */
  @Handle(priority = EventPriority.MONITOR)
  public void joined(PlayerJoinEvent e) {
    if (!stands.containsKey(e.player().uuid()) && terrain.live(e.player()) == 0) {
      ledger.settle(e.player());
    }
  }

  /** Takes the parapet down; {@code pay} returns the blocks still standing, where the player is, or where it stood. */
  private void fold(@Nullable PlayerRef p, Stand stand, boolean pay) {
    if (stand.done) {
      return;
    }
    stand.done = true;
    stands.remove(stand.owner, stand);
    stand.stop();
    int standing = 0;
    for (TemporaryTerrain.Lease lease : stand.leases) {
      standing += lease.cells().size();
      lease.release();
    }
    if (p == null || !pay || standing <= 0) {
      return;
    }
    ledger.pay(p, stand.type, standing, p.isDead() || !p.isOnline() ? stand.origin : p.location());
    GuardFx.cue(this, stand.origin, BlockingDeclarations.CUE_REDOUBT_FOLD, FxArgs.builder().id("block", stand.type).build(),
        FxPriority.AMBIENT, p, (FxEmitter fx) -> fx
            .dustBurst(SkillMaterial.ARCHITECT_MORTAR, 4, 0.4D, 0.6F)
            .sound(Sounds.BLOCK_STONE_BREAK, 0.3F, 1.2F));
  }

  /** One player's standing parapet: what it is made of, where it was raised, and the leases that hold its blocks. */
  private static final class Stand {
    private final UUID owner;
    private final Id type;
    private final Loc origin;
    private final long builtAt;
    private final List<TemporaryTerrain.Lease> leases = new CopyOnWriteArrayList<>();
    private volatile boolean done;
    private @Nullable TaskHandle task;

    private Stand(UUID owner, Id type, Loc origin, long builtAt) {
      this.owner = owner;
      this.type = type;
      this.origin = origin;
      this.builtAt = builtAt;
    }

    private int lifeTicks(Config c) {
      return (int) (c.durationMillis / MILLIS_PER_TICK) + c.leaseMarginTicks;
    }

    private void stop() {
      TaskHandle running = task;
      if (running != null) {
        running.cancel();
      }
    }
  }

  @ConfigDescription("Swap hands with the shield raised to build a curved parapet with an arrow slit from blocks you carry.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Parapet width in blocks at levels 1, 2 and 3.", impact = "Higher values cover more ground.")
    int[] widthByLevel = {5, 7, 9};
    @ConfigDoc(value = "Parapet height in blocks.", impact = "Higher values stop more shots and cost more blocks.")
    int height = 2;
    @ConfigDoc(value = "Blocks in front of you the middle of the parapet rises.", impact = "Higher values put it further out.")
    int ahead = 2;
    @ConfigDoc(value = "Ticks the parapet takes to rise from one end to the other.", impact = "Higher values build it more slowly.")
    int buildTicks = 5;
    @ConfigDoc(value = "Milliseconds the parapet stands before it folds.", impact = "Higher values hold the position longer.")
    long durationMillis = 120_000L;
    @ConfigDoc(value = "Blocks you may walk from the parapet before it folds.", impact = "Higher values let you roam further.")
    double returnDistance = 20D;
    @ConfigDoc(value = "Blocks within which swapping again folds the parapet; farther, it folds and raises a new one.", impact = "Higher values make the fold easier to reach.")
    double refoldDistance = 6D;
    @ConfigDoc(value = "Ticks between checks that the owner is still near and alive.", impact = "Lower values fold sooner.")
    int watchTicks = 5;
    @ConfigDoc(value = "Extra ticks the placed blocks are kept past the duration if the fold check fails.", impact = "Higher values leave blocks standing longer after a failure.")
    int leaseMarginTicks = 100;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 12_000L, 8_000L};
    }
  }
}
