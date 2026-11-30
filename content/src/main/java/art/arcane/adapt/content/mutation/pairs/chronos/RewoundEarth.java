package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Excavation, second ability: a Second Chance rewind also puts back the soft ground you dug in the
 * seconds before, and each block it puts back leaves your inventory.
 */
public final class RewoundEarth extends RewindAbility<RewoundEarth.Config> {
  private final Map<UUID, Deque<Dug>> journals = new ConcurrentHashMap<>();

  public RewoundEarth(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dirt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.block();
    if (e.isCancelled() || !ExcavationSoftFall.isSoftGround(block.type()) || getActiveLevel(player) <= 0) {
      return;
    }
    Deque<Dug> journal = journals.computeIfAbsent(player.uuid(), (UUID unused) -> new ArrayDeque<>());
    synchronized (journal) {
      if (journal.size() >= byLevel(getConfig().blocksByLevel, getMaxLevel())) {
        journal.pollFirst();
      }
      journal.addLast(new Dug(block, block.state(), System.currentTimeMillis()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Deque<Dug> journal = journals.remove(player.uuid());
    if (journal == null) {
      return Outcome.MISSED;
    }
    long since = System.currentTimeMillis() - getConfig().windowMillis;
    int left = byLevel(getConfig().blocksByLevel, use.level());
    int restored = 0;
    synchronized (journal) {
      Iterator<Dug> newest = journal.descendingIterator();
      while (newest.hasNext() && restored < left) {
        Dug dug = newest.next();
        Id item = dug.state().placementItem();
        if (dug.at() < since || !dug.block().isAir() || item.isAir()
            || !canBlockPlace(player, dug.block().location()) || player.inventory().removeItem(item, 1) < 1) {
          continue;
        }
        dug.block().setState(dug.state(), true);
        restored++;
      }
    }
    return restored > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    journals.remove(e.player().uuid());
  }

  private record Dug(BlockRef block, BlockStateRef state, long at) {
  }

  @ConfigDescription("A Second Chance rewind puts back the soft ground you dug just before.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks put back at levels 1, 2 and 3.", impact = "Higher values undo more digging.")
    int[] blocksByLevel = {16, 32, 64};
    @ConfigDoc(value = "How far back digging is put back, in milliseconds.", impact = "Higher values reach older digging.")
    long windowMillis = 10_000L;
  }
}
