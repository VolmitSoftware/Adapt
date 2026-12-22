package art.arcane.adapt.content.mutation.pairs.rift;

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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rift leading Architect, first ability: a blink or pearl that sets you down in open air lays a tinted glass floor
 * under your feet. It holds while you stand on it or on blocks you built off it, runs a timer once you leave, cracks
 * to white glass as a warning and goes; what you built off it stays.
 */
public final class SkyFooting extends PairAbility<SkyFooting.Config> {
  static final Id CUE = Id.adapt("rift/sky_footing");
  private static final Id TINTED_GLASS = Id.minecraft("tinted_glass");
  private static final Id CRACKED_GLASS = Id.minecraft("white_stained_glass");
  private static final Id SLOW_FALLING = Id.minecraft("slow_falling");
  private static final double FEET_PROBE = 0.05D;
  private static final double EDGE_PROBE = 0.3D;
  private static final int[][] FACES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "rift-sky-footing");
  private final MutationStore.PlayerSlot<Boolean> fallOnJoin = MutationStore.player(this, "fall_on_join",
      DataCodecs.BOOLEAN, 8);
  private final Map<UUID, Floor> floors = new ConcurrentHashMap<>();

  public SkyFooting(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tinted_glass"));
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    for (Floor floor : List.copyOf(floors.values())) {
      floor.close();
    }
    floors.clear();
    terrain.stop();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int size = byLevel(getConfig().sizeByLevel, level);
    statLore(v, size + " x " + size, 1);
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50L, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || getActiveLevel(player) <= 0 || !(RiftMoves.isPhase(e) || RiftMoves.isPearl(e))) {
      return;
    }
    RiftArrivals.afterArrival(e, (RiftArrivals.Arrival arrival) -> fire(player, null, player.location(), false));
  }

  /** A block the owner places against the floor, or against a block already built off it, keeps the floor held. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    Floor floor = floors.get(e.player().uuid());
    if (e.isCancelled() || floor == null || floor.attached.size() >= getConfig().attachedLimit) {
      return;
    }
    BlockRef placed = e.block();
    for (int[] face : FACES) {
      Spot beside = Spot.of(placed.world(), placed.x() + face[0], placed.y() + face[1], placed.z() + face[2]);
      if (floor.cells.contains(beside) || floor.attached.contains(beside)) {
        floor.attached.add(Spot.of(placed.world(), placed.x(), placed.y(), placed.z()));
        return;
      }
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(PlayerQuitEvent e) {
    PlayerRef player = e.player();
    Floor floor = floors.remove(player.uuid());
    if (floor == null) {
      return;
    }
    if (floor.standing(player)) {
      fallOnJoin.set(player, true);
    }
    floor.close();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    Floor floor = floors.remove(e.player().uuid());
    if (floor != null) {
      floor.close();
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    PlayerRef player = e.player();
    if (!Boolean.TRUE.equals(fallOnJoin.get(player))) {
      return;
    }
    fallOnJoin.clear(player);
    player.addEffect(EffectInstance.of(SLOW_FALLING, getConfig().rejoinSlowFallTicks, 0));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc at = player.location();
    if (!openAir(at)) {
      return Outcome.MISSED;
    }
    Floor old = floors.get(player.uuid());
    if (old != null && old.standing(player)) {
      return Outcome.MISSED;
    }
    int half = Math.max(0, byLevel(getConfig().sizeByLevel, use.level()) / 2);
    Floor floor = new Floor(at, half, byLevel(getConfig().holdTicksByLevel, use.level()));
    if (!floor.lay(player, TINTED_GLASS, life())) {
      return Outcome.MISSED;
    }
    if (old != null) {
      floors.remove(player.uuid(), old);
      old.close();
    }
    floors.put(player.uuid(), floor);
    int period = Math.max(1, getConfig().checkTicks);
    floor.task = AdaptApi.scheduler().repeatEntity(player, () -> floor.check(player), period, period,
        () -> end(player, floor));
    player.setFallDistance(0F);
    Vec3 velocity = player.velocity();
    player.setVelocity(new Vec3(velocity.x(), Math.max(0D, velocity.y()), velocity.z()));
    cue(player, floor, false);
    addStat(player, "rift.sky-footing.floors", 1);
    return Outcome.QUIET;
  }

  /** No block a player could stand on within the scan depth under the feet. */
  private boolean openAir(Loc at) {
    WorldRef world = at.world();
    for (int depth = 1; depth <= getConfig().groundScanDepth; depth++) {
      int y = at.blockY() - depth;
      if (y < world.minHeight()) {
        return true;
      }
      if (!world.blockAt(at.blockX(), y, at.blockZ()).isPassable()) {
        return false;
      }
    }
    return true;
  }

  private int life() {
    return Math.max(1, getConfig().checkTicks) * 4;
  }

  private void end(PlayerRef player, Floor floor) {
    floors.remove(player.uuid(), floor);
    floor.close();
  }

  private void cue(PlayerRef player, Floor floor, boolean cracking) {
    Loc center = floor.center.add(0D, 1D, 0D);
    FxArgs args = FxArgs.builder().number("radius", floor.half + 0.5D).flag("cracking", cracking).build();
    cue(center, new FxCue(CUE, args), FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter emitter) -> {
      if (cracking) {
        emitter.ring(Particles.END_ROD, floor.half + 0.5D, 8 + (floor.half * 4), 0.05D)
            .sound(Sounds.BLOCK_GLASS_BREAK, 0.5F, 1.4F);
        return;
      }
      emitter.ring(Particles.END_ROD, floor.half + 0.5D, 8 + (floor.half * 4), 0.05D)
          .burst(Particles.END_ROD, 4, 0.3D)
          .sound(Sounds.BLOCK_AMETHYST_CLUSTER_PLACE, 0.7F, 1.1F)
          .sound(Sounds.BLOCK_GLASS_PLACE, 0.6F, 1.2F);
    });
  }

  private record Spot(UUID world, int x, int y, int z) {
    private static Spot of(WorldRef world, int x, int y, int z) {
      return new Spot(world.uid(), x, y, z);
    }
  }

  /** One floor: its cells, the blocks built off it, the lease that holds the glass and the leave timer. */
  private final class Floor {
    private final Loc center;
    private final int half;
    private final int holdTicks;
    private final List<BlockRef> planned = new ArrayList<>();
    private final Set<Spot> cells = ConcurrentHashMap.newKeySet();
    private final Set<Spot> attached = ConcurrentHashMap.newKeySet();
    private volatile @Nullable TemporaryTerrain.Lease lease;
    private volatile @Nullable TaskHandle task;
    private int offTicks;
    private int leftTicks = -1;
    private int warnLeft = -1;
    private boolean closed;

    private Floor(Loc at, int half, int holdTicks) {
      this.half = half;
      this.holdTicks = holdTicks;
      WorldRef world = at.world();
      int y = at.blockY() - 1;
      this.center = new Loc(world, at.blockX() + 0.5D, y, at.blockZ() + 0.5D);
      for (int dx = -half; dx <= half; dx++) {
        for (int dz = -half; dz <= half; dz++) {
          planned.add(world.blockAt(at.blockX() + dx, y, at.blockZ() + dz));
        }
      }
    }

    /** Lays the floor as {@code type}, only into open cells the owner may build in; false when none took. */
    private boolean lay(PlayerRef player, Id type, int lifeTicks) {
      BlockStateRef state = AdaptApi.platform().host().items().blockState(type);
      List<TemporaryTerrain.BlockChange> changes = new ArrayList<>();
      for (BlockRef cell : planned) {
        if ((cell.isAir() || cell.isReplaceable()) && !cell.isLiquid() && canBlockPlace(player, cell.location())) {
          changes.add(new TemporaryTerrain.BlockChange(cell, state));
        }
      }
      TemporaryTerrain.Lease laid = changes.isEmpty() ? null
          : terrain.place(player, changes, lifeTicks, new TemporaryTerrain.Rules(false, true, 1, true, true, null));
      if (laid == null || laid.cells().isEmpty()) {
        return false;
      }
      lease = laid;
      cells.clear();
      for (BlockRef cell : laid.cells()) {
        cells.add(Spot.of(cell.world(), cell.x(), cell.y(), cell.z()));
      }
      return true;
    }

    /** Whether the owner stands on a floor cell or a block built off the floor. */
    private boolean standing(PlayerRef player) {
      Loc at = player.location();
      if (!at.world().uid().equals(center.world().uid())) {
        return false;
      }
      int y = (int) Math.floor(at.y() - FEET_PROBE);
      for (double dx = -EDGE_PROBE; dx <= EDGE_PROBE; dx += EDGE_PROBE) {
        for (double dz = -EDGE_PROBE; dz <= EDGE_PROBE; dz += EDGE_PROBE) {
          Spot under = Spot.of(at.world(), (int) Math.floor(at.x() + dx), y, (int) Math.floor(at.z() + dz));
          if (cells.contains(under) || attached.contains(under)) {
            return true;
          }
        }
      }
      return false;
    }

    private void check(PlayerRef player) {
      if (closed) {
        return;
      }
      int period = Math.max(1, getConfig().checkTicks);
      TemporaryTerrain.Lease held = lease;
      if (held == null || !held.live()) {
        end(player, this);
        return;
      }
      held.extend(period);
      boolean standing = standing(player);
      if (warnLeft >= 0) {
        if (standing) {
          held.release();
          offTicks = 0;
          leftTicks = -1;
          warnLeft = -1;
          if (!lay(player, TINTED_GLASS, life())) {
            end(player, this);
          }
          return;
        }
        warnLeft -= period;
        if (warnLeft <= 0) {
          end(player, this);
        }
        return;
      }
      if (standing) {
        offTicks = 0;
        leftTicks = -1;
        return;
      }
      offTicks += period;
      Loc at = player.location();
      boolean far = !at.sameWorld(center) || at.distance(center) > getConfig().leaveDistance;
      if (leftTicks < 0) {
        if (offTicks >= getConfig().offFloorGraceTicks || far) {
          leftTicks = 0;
        }
        return;
      }
      leftTicks += period;
      if (leftTicks >= holdTicks) {
        crack(player);
      }
    }

    /** The floor turns to cracked white glass for the warning, then goes. */
    private void crack(PlayerRef player) {
      TemporaryTerrain.Lease held = lease;
      if (held != null) {
        held.release();
      }
      warnLeft = Math.max(1, getConfig().warnTicks);
      if (!lay(player, CRACKED_GLASS, warnLeft + life())) {
        end(player, this);
        return;
      }
      cue(player, this, true);
    }

    private void close() {
      if (closed) {
        return;
      }
      closed = true;
      TaskHandle running = task;
      task = null;
      if (running != null) {
        running.cancel();
      }
      TemporaryTerrain.Lease held = lease;
      if (held != null) {
        held.release();
      }
    }
  }

  @ConfigDescription("A blink or pearl that sets you down in open air lays a tinted glass floor under you to build from.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Floor width in blocks at levels 1, 2 and 3; odd numbers center it on you.", impact = "Higher values lay a wider floor.")
    int[] sizeByLevel = {3, 3, 5};
    @ConfigDoc(value = "How long the floor lasts once you have left it, in ticks, at levels 1, 2 and 3.", impact = "Higher values give more time to come back to it.")
    int[] holdTicksByLevel = {400, 800, 1200};
    @ConfigDoc(value = "Blocks under your feet searched for ground; any found means no floor.", impact = "Higher values lay floors only higher above the ground.")
    int groundScanDepth = 5;
    @ConfigDoc(value = "Distance from the floor in blocks that counts as having left it at once.", impact = "Higher values let you wander farther before the timer starts.")
    double leaveDistance = 8D;
    @ConfigDoc(value = "Ticks off the floor before its timer starts.", impact = "Higher values forgive longer jumps and falls.")
    int offFloorGraceTicks = 60;
    @ConfigDoc(value = "Ticks the floor shows as cracked white glass before it goes.", impact = "Higher values give a longer warning.")
    int warnTicks = 60;
    @ConfigDoc(value = "Ticks of Slow Falling given on your next login when you logged out standing on the floor.", impact = "Higher values give a longer safe fall after a rejoin.")
    int rejoinSlowFallTicks = 200;
    @ConfigDoc(value = "Ticks between checks of whether you stand on the floor.", impact = "Lower values react sooner at a small cost.")
    int checkTicks = 10;
    @ConfigDoc(value = "Most blocks built off the floor that are tracked as part of it.", impact = "Higher values keep larger builds counting as the floor.")
    int attachedLimit = 512;
  }
}
