package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectDemolition;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Architect, second ability: an Hourglass Guard save pulls the last blocks you placed back through
 * time into a ring around you. A few seconds later each one that still stands in the ring returns to where it was.
 */
public final class HourglassShelter extends GuardSave<HourglassShelter.Config> {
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
        || ArchitectDemolition.keepsContentsInItem(e.block().type())) {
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
            || source.location().distanceSquared(feet) > reachSquared || !canBlockBreak(player, source.location())) {
          continue;
        }
        newest.remove();
        BlockRef slot = ring.get(moved.size());
        BlockStateRef state = source.state();
        source.setType(AIR, false);
        slot.setState(state, false);
        moved.add(new Moved(source, slot, state));
      }
    }
    if (moved.isEmpty()) {
      return Outcome.MISSED;
    }
    long holdTicks = byLevel(getConfig().holdMillisByLevel, use.level()) / 50L;
    AdaptApi.scheduler().runAt(feet, () -> giveBack(moved), holdTicks);
    fx(feet.add(0D, 1D, 0D), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .ring(Particles.END_ROD, 2D, 16, 0.2D)
        .sound(Sounds.BLOCK_WOOD_PLACE, 0.7F, 0.6F);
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

  private static void giveBack(List<Moved> moved) {
    for (Moved entry : moved) {
      if (!entry.state().type().equals(entry.slot().type())) {
        continue;
      }
      if (entry.source().isAir()) {
        entry.slot().setType(AIR, false);
        entry.source().setState(entry.state(), false);
      }
    }
  }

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
