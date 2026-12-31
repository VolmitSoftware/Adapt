package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BlockClicks;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.mutation.pairs.FallGuard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Kinetics leading Architect, second ability: right-click the ground with a mace and a column of the blocks you carry
 * rises under your feet and throws you past its top, so the next smash counts the whole climb as its fall. The launch
 * takes no fall damage, and the column crumbles back into your inventory a few seconds later.
 */
public final class PillarLaunch extends PairAbility<PillarLaunch.Config> {
  static final Id CUE = Id.adapt("kinetics/pillar_launch");
  private static final long MILLIS_PER_TICK = 50L;
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "kinetics-architect-pillar");
  private final KineticsBlocks ledger = new KineticsBlocks(this);
  private final Map<UUID, Stand> stands = playerState();
  private final Map<UUID, Charges> charges = playerState();

  public PillarLaunch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("quartz_pillar"));
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    for (Stand stand : List.copyOf(stands.values())) {
      crumble(AdaptApi.platform().host().player(stand.owner), stand);
    }
    stands.clear();
    terrain.stop();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().heightByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().chargesByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().regenMillisByLevel, level), 0), 3);
  }

  /** A right click with a mace that vanilla would not give to the clicked block. */
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    if (e.isCancelled() || !e.action().isRightClick() || e.hand() != Hand.MAIN_HAND
        || !ItemKinds.isMace(p.inventory().mainHand()) || getActiveLevel(p) <= 0 || BlockClicks.opensBlock(e)) {
      return;
    }
    fire(p, null, p.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Config c = getConfig();
    if (!p.isOnGround() || p.vehicle() != null || p.isGliding() || p.isSwimming() || p.isInWater()) {
      return Outcome.MISSED;
    }
    Charges held = refresh(p, use.level());
    Id type = KineticsBlocks.pick(p);
    if (held.count() <= 0 || type == null) {
      return Outcome.MISSED;
    }
    List<BlockRef> column = column(p, Math.min(byLevel(c.heightByLevel, use.level()), KineticsBlocks.carried(p, type)));
    if (column.size() < c.minHeight) {
      return Outcome.MISSED;
    }
    spend(p, held, use.level());
    double rise = column.size() + clearAbove(column.get(column.size() - 1));
    Vec3 velocity = p.velocity();
    MotionPush.velocity(p, new Vec3(velocity.x(), ThreshingWind.launchSpeed(rise), velocity.z()));
    FallGuard.arm(p, this, c.guardMillis, true);
    Stand stand = new Stand(p.uuid(), type, column, p.location(), c.crumbleTicks + c.leaseMarginTicks);
    Stand previous = stands.put(p.uuid(), stand);
    if (previous != null) {
      crumble(p, previous);
    }
    stand.task = AdaptApi.scheduler().repeatEntity(p, () -> grow(p, stand), 1L, 1L, stand::stop);
    AdaptApi.scheduler().runEntity(p, () -> crumble(p, stand), c.crumbleTicks, () -> crumble(null, stand));
    show(p, stand, false);
    return Outcome.QUIET;
  }

  /** The air cells from the player's feet upward, up to {@code limit}, stopping at the first cell that is not air or not allowed. */
  private List<BlockRef> column(PlayerRef p, int limit) {
    List<BlockRef> cells = new ArrayList<>(limit);
    BlockRef feet = p.world().blockAt(p.location());
    for (int row = 0; row < limit; row++) {
      BlockRef cell = feet.relative(0, row, 0);
      if (!cell.isAir() || !canBlockPlace(p, cell.location())) {
        break;
      }
      cells.add(cell);
    }
    return cells;
  }

  private int clearAbove(BlockRef top) {
    int free = 0;
    for (int step = 1; step <= getConfig().overshoot; step++) {
      if (!top.relative(0, step, 0).isAir()) {
        break;
      }
      free++;
    }
    return free;
  }

  /** Lays every cell the player's feet have cleared, so the column builds up behind the rise. */
  private void grow(PlayerRef p, Stand stand) {
    if (stand.done || !p.isValid() || p.isDead()) {
      stand.stop();
      return;
    }
    stand.age++;
    double feet = p.location().y();
    List<TemporaryTerrain.BlockChange> batch = new ArrayList<>();
    BlockStateRef state = AdaptApi.platform().host().items().blockState(stand.type);
    while (stand.next < stand.cells.size() && feet >= stand.cells.get(stand.next).y() + 1D) {
      batch.add(new TemporaryTerrain.BlockChange(stand.cells.get(stand.next), state));
      stand.next++;
    }
    if (!batch.isEmpty()) {
      lay(p, stand, batch);
    }
    if (stand.next >= stand.cells.size() || stand.age >= getConfig().placeTicks) {
      stand.stop();
    }
  }

  private void lay(PlayerRef p, Stand stand, List<TemporaryTerrain.BlockChange> batch) {
    TemporaryTerrain.Rules rules = new TemporaryTerrain.Rules(false, true, 1, true, true,
        (BlockRef broken) -> ledger.lose(p, stand.type, 1));
    TemporaryTerrain.Lease lease = terrain.place(p, batch, stand.lifeTicks, rules);
    if (lease == null) {
      return;
    }
    int placed = lease.cells().size();
    if (placed <= 0 || !ledger.take(p, stand.type, placed)) {
      lease.release();
      return;
    }
    stand.leases.add(lease);
  }

  /** Takes the pillar down top first: every block still standing goes back to the owner. */
  private void crumble(@Nullable PlayerRef p, Stand stand) {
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
    if (p == null || standing <= 0) {
      return;
    }
    ledger.pay(p, stand.type, standing, p.isDead() || !p.isOnline() ? stand.origin : p.location());
    show(p, stand, true);
  }

  private void show(PlayerRef p, Stand stand, boolean crumbling) {
    BlockStateRef state = AdaptApi.platform().host().items().blockState(stand.type);
    int height = stand.cells.size();
    cue(stand.origin, new FxCue(CUE, KineticsKit.args(this).id("block", stand.type).integer("height", height)
            .flag("crumble", crumbling).build()), crumbling ? FxPriority.AMBIENT : FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> {
          if (crumbling) {
            fx.column(Particles.blockCrack(state), 24, height).sound(Sounds.BLOCK_STONE_BREAK, 0.6F, 0.9F);
          } else {
            fx.column(Particles.blockCrack(state), 12, height).sound(Sounds.BLOCK_STONE_PLACE, 0.9F, 0.8F);
          }
        });
  }

  /** The charges the player holds now: the stored count plus every full recovery period since it was last spent. */
  private Charges refresh(PlayerRef p, int level) {
    int max = byLevel(getConfig().chargesByLevel, level);
    long regen = Math.max(1L, byLevel(getConfig().regenMillisByLevel, level) / MILLIS_PER_TICK);
    long now = AdaptApi.clock().tick();
    Charges held = charges.get(p.uuid());
    if (held == null) {
      return new Charges(max, now);
    }
    int count = Math.min(held.count(), max);
    long since = held.since();
    if (count >= max) {
      return new Charges(max, now);
    }
    long gained = (now - since) / regen;
    if (gained > 0L) {
      count = (int) Math.min(max, count + gained);
      since = count >= max ? now : since + gained * regen;
    }
    return new Charges(count, since);
  }

  private void spend(PlayerRef p, Charges held, int level) {
    int max = byLevel(getConfig().chargesByLevel, level);
    long regenMillis = byLevel(getConfig().regenMillisByLevel, level);
    long since = held.count() >= max ? AdaptApi.clock().tick() : held.since();
    charges.put(p.uuid(), new Charges(held.count() - 1, since));
    if (held.count() - 1 <= 0) {
      HudStatus.cooldown(p, this, regenMillis);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void left(PlayerQuitEvent e) {
    Stand stand = stands.get(e.player().uuid());
    if (stand != null) {
      crumble(null, stand);
    }
  }

  /** Blocks a crash or a quit left owed come back once, when the player is on and has no pillar up. */
  @Handle(priority = EventPriority.MONITOR)
  public void joined(PlayerJoinEvent e) {
    if (!stands.containsKey(e.player().uuid()) && terrain.live(e.player()) == 0) {
      ledger.settle(e.player());
    }
  }

  private record Charges(int count, long since) {
  }

  /** One player's pillar: its cells bottom to top, how many are laid, and the leases that hold them. */
  private static final class Stand {
    private final UUID owner;
    private final Id type;
    private final List<BlockRef> cells;
    private final Loc origin;
    private final int lifeTicks;
    private final List<TemporaryTerrain.Lease> leases = new CopyOnWriteArrayList<>();
    private volatile boolean done;
    private int next;
    private int age;
    private @Nullable TaskHandle task;

    private Stand(UUID owner, Id type, List<BlockRef> cells, Loc origin, int lifeTicks) {
      this.owner = owner;
      this.type = type;
      this.cells = cells;
      this.origin = origin;
      this.lifeTicks = lifeTicks;
    }

    private void stop() {
      TaskHandle running = task;
      if (running != null) {
        running.cancel();
      }
    }
  }

  @ConfigDescription("Right-click the ground with a mace to raise a pillar of your blocks under you and launch off its top; the next smash counts the whole climb.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Pillar height in blocks at levels 1, 2 and 3; the launch carries you two blocks past the top.", impact = "Higher values give taller smashes and cost more blocks.")
    int[] heightByLevel = {4, 6, 8};
    @ConfigDoc(value = "Launches held at once at levels 1, 2 and 3.", impact = "Higher values allow more launches in a row.")
    int[] chargesByLevel = {2, 2, 3};
    @ConfigDoc(value = "Milliseconds for one spent charge to come back at levels 1, 2 and 3.", impact = "Lower values bring charges back sooner.")
    long[] regenMillisByLevel = {8_000L, 6_000L, 5_000L};
    @ConfigDoc(value = "Ticks after the launch before the pillar crumbles and the blocks come back.", impact = "Higher values leave the pillar standing longer.")
    int crumbleTicks = 80;
    @ConfigDoc(value = "Blocks past the top of the pillar the launch carries you when the air above is clear.", impact = "Higher values add height to the smash.")
    int overshoot = 2;
    @ConfigDoc(value = "Fewest pillar blocks that can be raised; open air below this refuses the launch and keeps the charge.", impact = "Higher values need more headroom.")
    int minHeight = 3;
    @ConfigDoc(value = "Ticks the pillar keeps building behind the rise before the rest is dropped.", impact = "Higher values wait longer for a slow rise.")
    int placeTicks = 14;
    @ConfigDoc(value = "Longest time the launch's own fall takes no damage, in milliseconds.", impact = "Higher values cover longer flights.")
    long guardMillis = 15_000L;
    @ConfigDoc(value = "Ticks the placed blocks are kept past the crumble if it fails to run.", impact = "Higher values leave blocks standing longer after a failure.")
    int leaseMarginTicks = 100;
  }
}
