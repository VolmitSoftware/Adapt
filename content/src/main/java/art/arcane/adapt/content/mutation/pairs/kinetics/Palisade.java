package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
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
import art.arcane.adapt.content.adaptation.kinetics.KineticsHeavyFrame;
import art.arcane.adapt.content.adaptation.kinetics.KineticsImpalePin;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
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
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Kinetics leading Architect, third ability: brace with a spear for half a second and a wall of the blocks you carry
 * rises in front of you. You jab over it with a longer reach, spear hits on creatures beyond it pin one tier harder,
 * and when it comes down every block still standing goes back to your inventory.
 */
public final class Palisade extends PairAbility<Palisade.Config> {
  static final Id CUE = Id.adapt("kinetics/palisade");
  private static final String REACH_SLOT = "reach";
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "kinetics-architect-palisade");
  private final KineticsBlocks ledger = new KineticsBlocks(this);
  private final Map<UUID, Stand> stands = playerState();
  private final Map<UUID, Integer> holds = playerState();
  private final AtomicInteger holdSequence = new AtomicInteger();

  public Palisade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_brick_wall"));
    requires(KineticsHeavyFrame.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
    KineticsImpalePin.contributeTier(getId(), this::tierBonus);
  }

  @Override
  public void unregister() {
    for (Stand stand : List.copyOf(stands.values())) {
      fold(AdaptApi.platform().host().player(stand.owner), stand);
    }
    stands.clear();
    terrain.stop();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().widthByLevel, level), 0) + "x" + Format.f(byLevel(getConfig().heightByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().durationTicksByLevel, level) * 50D, 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  /** Sneaking with a spear starts the hold; letting go before it ends cancels it. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef p = e.player();
    if (!e.isSneaking()) {
      holds.remove(p.uuid());
      return;
    }
    if (getActiveLevel(p) <= 0 || !ItemKinds.isSpear(p.inventory().mainHand())) {
      return;
    }
    int token = holdSequence.incrementAndGet();
    holds.put(p.uuid(), token);
    AdaptApi.scheduler().runEntity(p, () -> held(p, token), getConfig().holdTicks);
  }

  private void held(PlayerRef p, int token) {
    Integer current = holds.get(p.uuid());
    if (current == null || current != token) {
      return;
    }
    holds.remove(p.uuid());
    if (p.isSneaking() && p.isOnGround() && ItemKinds.isSpear(p.inventory().mainHand()) && KineticsKit.braced(p)) {
      fire(p, null, p.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Config c = getConfig();
    Id type = KineticsBlocks.pick(p);
    Facing facing = Facing.of(p.location().yaw());
    BlockRef feet = p.world().blockAt(p.location());
    BlockRef middle = feet.relative(facing.dx * c.ahead, 0, facing.dz * c.ahead);
    if (type == null || !grounded(middle)) {
      return Outcome.MISSED;
    }
    int level = use.level();
    int half = byLevel(c.widthByLevel, level) / 2;
    int height = byLevel(c.heightByLevel, level);
    List<List<BlockRef>> columns = new ArrayList<>();
    int budget = KineticsBlocks.carried(p, type);
    for (int step = 0; step <= half && budget > 0; step++) {
      for (int side = step == 0 ? 0 : -1; side <= (step == 0 ? 0 : 1); side += 2) {
        List<BlockRef> cells = column(p, middle, facing, side * step, height, budget);
        budget -= cells.size();
        columns.add(cells);
      }
    }
    int planned = 0;
    for (List<BlockRef> cells : columns) {
      planned += cells.size();
    }
    if (planned <= 0) {
      return Outcome.MISSED;
    }
    Stand previous = stands.get(p.uuid());
    if (previous != null) {
      fold(p, previous);
    }
    Stand stand = new Stand(p.uuid(), type, middle.center(), facing, byLevel(c.widthByLevel, level), height,
        byLevel(c.durationTicksByLevel, level) + c.leaseMarginTicks);
    stands.put(p.uuid(), stand);
    BlockStateRef state = AdaptApi.platform().host().items().blockState(type);
    for (int index = 0; index < columns.size(); index++) {
      List<BlockRef> cells = columns.get(index);
      int delay = index == 0 ? 0 : (index + 1) / 2;
      if (delay == 0) {
        lay(p, stand, cells, state);
      } else {
        AdaptApi.scheduler().runEntity(p, () -> lay(p, stand, cells, state), delay);
      }
    }
    AdaptApi.scheduler().runEntity(p, () -> fold(p, stand), byLevel(c.durationTicksByLevel, level), () -> fold(null, stand));
    if (p.hasAttribute(Attributes.ENTITY_INTERACTION_RANGE) && c.reachBonus > 0D) {
      AdaptAttributeService.get().applyTimed(p, getId().toString(), REACH_SLOT, Attributes.ENTITY_INTERACTION_RANGE,
          c.reachBonus, AttributeOperation.ADD_VALUE, byLevel(c.durationTicksByLevel, level));
    }
    show(p, stand, state, false);
    HudStatus.cooldown(p, this, cooldownMillis(level));
    return Outcome.QUIET;
  }

  /** Whether the middle of the wall stands on open ground: an air cell over a solid floor. */
  private static boolean grounded(BlockRef middle) {
    return middle.isAir() && middle.relative(0, -1, 0).isSolid();
  }

  /**
   * One column of the wall at {@code offset} along it: the air cells above the floor, stepping one block up or down
   * for uneven ground, stopping at the first cell that is not air or not allowed.
   */
  private List<BlockRef> column(PlayerRef p, BlockRef middle, Facing facing, int offset, int height, int budget) {
    BlockRef base = middle.relative(-facing.dz * offset, 0, facing.dx * offset);
    if (!base.isAir() && !base.isReplaceable() && base.isSolid() && base.relative(0, 1, 0).isAir()) {
      base = base.relative(0, 1, 0);
    } else if (base.isAir() && !base.relative(0, -1, 0).isSolid() && base.relative(0, -2, 0).isSolid()) {
      base = base.relative(0, -1, 0);
    }
    List<BlockRef> cells = new ArrayList<>(height);
    for (int row = 0; row < height && cells.size() < budget; row++) {
      BlockRef cell = base.relative(0, row, 0);
      if (!cell.isAir() || !canBlockPlace(p, cell.location())) {
        break;
      }
      cells.add(cell);
    }
    return cells;
  }

  private void lay(PlayerRef p, Stand stand, List<BlockRef> cells, BlockStateRef state) {
    if (stand.done || stands.get(stand.owner) != stand || !p.isValid() || p.isDead() || cells.isEmpty()) {
      return;
    }
    int fits = Math.min(cells.size(), KineticsBlocks.carried(p, stand.type));
    if (fits <= 0) {
      return;
    }
    List<TemporaryTerrain.BlockChange> changes = new ArrayList<>(fits);
    for (BlockRef cell : cells.subList(0, fits)) {
      changes.add(new TemporaryTerrain.BlockChange(cell, state));
    }
    TemporaryTerrain.Rules rules = new TemporaryTerrain.Rules(false, true, 1, true, true,
        (BlockRef broken) -> ledger.lose(p, stand.type, 1));
    TemporaryTerrain.Lease lease = terrain.place(p, changes, stand.lifeTicks, rules);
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

  /** Takes the wall down: every block still standing goes back to the owner, or to the ground where the wall stood. */
  private void fold(@Nullable PlayerRef p, Stand stand) {
    if (stand.done) {
      return;
    }
    stand.done = true;
    stands.remove(stand.owner, stand);
    int standing = 0;
    for (TemporaryTerrain.Lease lease : stand.leases) {
      standing += lease.cells().size();
      lease.release();
    }
    if (p == null || standing <= 0) {
      return;
    }
    Loc site = p.isDead() || !p.isOnline() ? stand.middle() : p.location();
    ledger.pay(p, stand.type, standing, site);
    show(p, stand, AdaptApi.platform().host().items().blockState(stand.type), true);
  }

  private void show(PlayerRef p, Stand stand, BlockStateRef state, boolean sinking) {
    Loc at = stand.middle();
    Vec3 along = new Vec3(stand.facing.dx, 0D, stand.facing.dz);
    cue(at, new FxCue(CUE, KineticsKit.args(this).id("block", stand.type).integer("width", stand.width).integer("height", stand.height)
            .vector("direction", along).flag("sink", sinking).build()), sinking ? FxPriority.AMBIENT : FxPriority.COMBAT,
        FxKind.AESTHETIC, p, (FxEmitter fx) -> {
          if (sinking) {
            fx.burst(Particles.blockCrack(state), 24, 1.2D).sound(Sounds.BLOCK_STONE_BREAK, 0.5F, 0.9F);
          } else {
            fx.burst(Particles.blockCrack(state), 18, 1.2D).sound(Sounds.BLOCK_STONE_PLACE, 0.9F, 0.7F);
          }
        });
  }

  /** Impale Pin's extra slowness tier: the owner behind a standing wall pinning a creature on its far side. */
  int tierBonus(PlayerRef p, LivingRef target) {
    Stand stand = stands.get(p.uuid());
    if (stand == null || stand.done || target instanceof PlayerRef || getActiveLevel(p) <= 0
        || !p.world().uid().equals(stand.middle().world().uid())) {
      return 0;
    }
    Vec3 toward = new Vec3(stand.facing.dx, 0D, stand.facing.dz);
    Vec3 middle = stand.middle().position();
    Vec3 owner = p.location().position().subtract(middle);
    Vec3 beyond = target.location().position().subtract(middle);
    boolean behind = owner.dot(toward) < 0D && owner.length() <= getConfig().coverRadius;
    return behind && beyond.dot(toward) > 0D ? getConfig().pinTierBonus : 0;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void left(PlayerQuitEvent e) {
    holds.remove(e.player().uuid());
    Stand stand = stands.get(e.player().uuid());
    if (stand != null) {
      fold(null, stand);
    }
  }

  /** Blocks a crash or a quit left owed come back once, when the player is on and has no wall up. */
  @Handle(priority = EventPriority.MONITOR)
  public void joined(PlayerJoinEvent e) {
    if (!stands.containsKey(e.player().uuid()) && terrain.live(e.player()) == 0) {
      ledger.settle(e.player());
    }
  }

  /** The cardinal direction a yaw faces: the wall runs across it. */
  record Facing(int dx, int dz) {
    static Facing of(float yaw) {
      Vec3 look = Vec3.fromRotation(yaw, 0F);
      if (Math.abs(look.x()) >= Math.abs(look.z())) {
        return new Facing(look.x() >= 0D ? 1 : -1, 0);
      }
      return new Facing(0, look.z() >= 0D ? 1 : -1);
    }
  }

  /** One player's standing wall: what it is made of, where its middle stands, and the leases that hold its blocks. */
  private static final class Stand {
    private final UUID owner;
    private final Id type;
    private final Loc middle;
    private final Facing facing;
    private final int width;
    private final int height;
    private final int lifeTicks;
    private final List<TemporaryTerrain.Lease> leases = new CopyOnWriteArrayList<>();
    private volatile boolean done;

    private Stand(UUID owner, Id type, Loc middle, Facing facing, int width, int height, int lifeTicks) {
      this.owner = owner;
      this.type = type;
      this.middle = middle;
      this.facing = facing;
      this.width = width;
      this.height = height;
      this.lifeTicks = lifeTicks;
    }

    private Loc middle() {
      return middle;
    }
  }

  @ConfigDescription("Brace with a spear to raise a wall of your blocks in front of you; your spear reaches farther from behind it and pins harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Wall width in blocks at levels 1, 2 and 3; keep odd.", impact = "Higher values cover more ground and cost more blocks.")
    int[] widthByLevel = {3, 5, 5};
    @ConfigDoc(value = "Wall height in blocks at levels 1, 2 and 3.", impact = "Higher values stop more shots and cost more blocks.")
    int[] heightByLevel = {2, 2, 3};
    @ConfigDoc(value = "Ticks the wall stands at levels 1, 2 and 3.", impact = "Higher values hold the cover longer.")
    int[] durationTicksByLevel = {120, 160, 200};
    @ConfigDoc(value = "Blocks in front of you the middle of the wall rises.", impact = "Higher values put it further out.")
    int ahead = 2;
    @ConfigDoc(value = "Ticks the brace is held before the wall rises.", impact = "Higher values make the wall slower to call.")
    int holdTicks = 10;
    @ConfigDoc(value = "Extra reach your spear has while the wall stands, in blocks.", impact = "Higher values let you jab farther over the wall.")
    double reachBonus = 1D;
    @ConfigDoc(value = "Extra Impale Pin slowness tiers on creatures beyond the wall.", impact = "Higher values pin harder from behind it.")
    int pinTierBonus = 1;
    @ConfigDoc(value = "Blocks from the wall's middle in which you count as behind it.", impact = "Higher values keep the pin bonus further back.")
    double coverRadius = 4D;
    @ConfigDoc(value = "Ticks the placed blocks are kept past the duration if the fold fails to run.", impact = "Higher values leave blocks standing longer after a failure.")
    int leaseMarginTicks = 100;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
