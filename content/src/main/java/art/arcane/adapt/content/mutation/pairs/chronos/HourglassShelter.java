package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectDemolition;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Chronos leading Architect, second ability: an Hourglass Guard save pulls the last blocks you placed back through
 * time into a ring around you. A few seconds later each one that still stands in the ring returns to where it was.
 */
public final class HourglassShelter extends GuardSave<HourglassShelter.Config> {
  private static final Id CUE = Id.adapt("chronos/hourglass_shelter");

  private static final Id AIR = Id.minecraft("air");
  private static final int[][] RING = {
      {2, 0}, {-2, 0}, {0, 2}, {0, -2}, {2, 1}, {2, -1}, {-2, 1}, {-2, -1}, {1, 2}, {-1, 2}, {1, -2}, {-1, -2}};
  private final Map<UUID, Deque<Placed>> placed = new ConcurrentHashMap<>();

  public HourglassShelter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bamboo"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().holdMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !e.canBuild() || getActiveLevel(player) <= 0
        || ArchitectDemolition.keepsContentsInItem(e.block().type()) || e.block().blockEntityData() != null) {
      return;
    }
    Deque<Placed> record = placed.computeIfAbsent(player.uuid(), (UUID unused) -> new ArrayDeque<>());
    synchronized (record) {
      if (record.size() >= getConfig().recordSize) {
        record.pollFirst();
      }
      record.addLast(new Placed(e.block(), e.block().state(), System.currentTimeMillis()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Deque<Placed> record = placed.get(player.uuid());
    if (record == null) {
      return Outcome.MISSED;
    }
    Loc feet = player.location();
    WorldRef world = feet.world();
    List<BlockRef> ring = ringSlots(player, world, feet);
    List<Moved> moved = new ArrayList<>();
    long oldest = System.currentTimeMillis() - getConfig().recordMillis;
    double reachSquared = getConfig().reach * getConfig().reach;
    int limit = Math.min(ring.size(), byLevel(getConfig().blocksByLevel, use.level()));
    synchronized (record) {
      Iterator<Placed> newest = record.descendingIterator();
      while (newest.hasNext() && moved.size() < limit) {
        Placed entry = newest.next();
        BlockRef source = entry.block();
        if (entry.at() < oldest || !source.world().equals(world) || !entry.state().type().equals(source.type())
            || source.blockEntityData() != null
            || source.location().distanceSquared(feet) > reachSquared || !canBlockBreak(player, source.location())) {
          continue;
        }
        newest.remove();
        BlockRef slot = ring.get(moved.size());
        BlockStateRef state = source.state();
        source.setType(AIR, false);
        if (!fly(player, source, slot, state, moved.size())) {
          slot.setState(state, false);
        }
        moved.add(new Moved(source, slot, state));
      }
    }
    if (moved.isEmpty()) {
      return Outcome.MISSED;
    }
    long holdTicks = byLevel(getConfig().holdMillisByLevel, use.level()) / 50L;
    AdaptApi.scheduler().runAt(feet, () -> giveBack(player, moved), holdTicks);
    cue(feet.add(0D, 1D, 0D), FxCue.of(CUE), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> {
      cueFx.sound(Sounds.BLOCK_WOOD_PLACE, 0.7F, 0.6F);
      ChronosCues.shelterRig(this, feet, player, 2D);
      ChronosCues.marksRig(this, feet, FxKind.AESTHETIC, player, 2.3D, 2D);
    });
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    placed.remove(e.player().uuid());
  }

  private List<BlockRef> ringSlots(PlayerRef player, WorldRef world, Loc feet) {
    List<BlockRef> slots = new ArrayList<>();
    for (int dy = 0; dy <= 1; dy++) {
      for (int[] offset : RING) {
        BlockRef slot = world.blockAt(feet.blockX() + offset[0], feet.blockY() + dy, feet.blockZ() + offset[1]);
        if (slot.isAir() && canBlockPlace(player, slot.location())) {
          slots.add(slot);
        }
      }
    }
    return slots;
  }

  private static void giveBack(PlayerRef player, List<Moved> moved) {
    int index = 0;
    for (Moved entry : moved) {
      if (!entry.state().type().equals(entry.slot().type())) {
        continue;
      }
      if (entry.source().isAir()) {
        entry.slot().setType(AIR, false);
        if (!fly(player, entry.slot(), entry.source(), entry.state(), index++)) {
          entry.source().setState(entry.state(), false);
        }
      }
    }
  }

  /**
   * Where thrown blocks are real, {@code state} lifts out of {@code from} as a thrown block and is set at {@code to}
   * when it lands there, newest first one tick apart; false where it cannot fly and is set at once instead.
   */
  private static boolean fly(PlayerRef player, BlockRef from, BlockRef to, BlockStateRef state, int order) {
    if (!ThrownPort.current().available()) {
      return false;
    }
    Loc start = from.location().add(0.5D, 0.5D, 0.5D);
    Vec3 travel = to.location().add(0.5D, 0.5D, 0.5D).position().subtract(start.position());
    int ticks = FLIGHT_TICKS + order;
    Vec3 velocity = new Vec3(travel.x() / ticks, (travel.y() / ticks) + (FLIGHT_GRAVITY * ticks / 2D), travel.z() / ticks);
    AtomicBoolean set = new AtomicBoolean();
    Runnable place = () -> AdaptApi.scheduler().runAt(to.location(), () -> {
      if (set.compareAndSet(false, true) && to.isAir()) {
        to.setState(state, false);
      }
    });
    Optional<Thrown> thrown = ThrownPort.current().throwBlock(player, state, start, velocity,
        ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_BLOCK).gravity(FLIGHT_GRAVITY).drag(0D).spin(0D)
            .lifetimeTicks(ticks + 4).onHit((ThrownHit hit) -> {
              hit.thrown().remove();
              place.run();
            }).build());
    if (thrown.isEmpty()) {
      return false;
    }
    AdaptApi.scheduler().runAt(to.location(), () -> {
      thrown.get().remove();
      place.run();
    }, ticks);
    return true;
  }

  private static final int FLIGHT_TICKS = 8;
  private static final double FLIGHT_GRAVITY = 0.04D;

  private record Placed(BlockRef block, BlockStateRef state, long at) {
  }

  private record Moved(BlockRef source, BlockRef slot, BlockStateRef state) {
  }

  @ConfigDescription("An Hourglass Guard save pulls your last placed blocks into a ring around you for a few seconds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks pulled into the ring at levels 1, 2 and 3.", impact = "Higher values build a fuller shelter.")
    int[] blocksByLevel = {8, 12, 16};
    @ConfigDoc(value = "How long the ring holds at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the shelter up longer.")
    long[] holdMillisByLevel = {3000L, 4000L, 5000L};
    @ConfigDoc(value = "How many recent placements are remembered per player.", impact = "Higher values keep more blocks to pull, at a small memory cost.")
    int recordSize = 16;
    @ConfigDoc(value = "How old a placement may be and still be pulled, in milliseconds.", impact = "Higher values reach older builds.")
    long recordMillis = 120_000L;
    @ConfigDoc(value = "How far from you a placed block may be and still be pulled, in blocks.", impact = "Higher values reach blocks farther away.")
    double reach = 16D;
  }
}
