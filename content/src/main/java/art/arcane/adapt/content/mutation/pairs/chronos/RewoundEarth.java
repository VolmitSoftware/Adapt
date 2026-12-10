package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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
  private static final int FLIGHT_TICKS = 8;
  private static final FlyInSpec FLIGHT = new FlyInSpec(1, FLIGHT_TICKS, 0.5D, null);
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

  /**
   * The newest dug block first: its item flies from the player to the spot, the block's destroy stages run backward
   * there, and it sets as the stages close; something else filling the spot meanwhile gets the item back to the player.
   */
  private void rebuild(PlayerRef player, Dug dug, Id item, int cost, int order) {
    BlockRef block = dug.block();
    Loc spot = block.location().add(0.5D, 0.5D, 0.5D);
    long delay = FLIGHT_TICKS + (order * 2L);
    AdaptApi.scheduler().runAt(spot, () -> FlyInPort.current().fly(AdaptApi.platform().host().items().create(item, cost),
        player.location().add(0D, 1D, 0D), spot, FLIGHT), Math.max(1L, order * 2L));
    AdaptApi.scheduler().runAt(spot, () -> {
      if (block.isAir()) {
        block.setState(dug.state(), true);
        XpProvenance.recordPlacement(block);
      } else {
        AdaptApi.scheduler().runEntity(player, () -> {
          for (ItemRef leftover : player.inventory().addItem(AdaptApi.platform().host().items().create(item, cost))) {
            player.world().dropItemNaturally(player.location().position(), leftover);
          }
        });
      }
    }, delay);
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
        int cost = placementCost(dug.state());
        if (dug.at() < since || !dug.block().isAir() || item.isAir()
            || !canBlockPlace(player, dug.block().location()) || !player.inventory().contains(item, cost)) {
          continue;
        }
        player.inventory().removeItem(item, cost);
        if (FlyInPort.current().available() && dug.block().location().sameWorld(player.location())) {
          rebuild(player, dug, item, cost, restored);
        } else {
          dug.block().setState(dug.state(), true);
          XpProvenance.recordPlacement(dug.block());
        }
        restored++;
      }
    }
    return restored > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** Items a state takes to place: one per snow layer, one for any other block. */
  private static int placementCost(BlockStateRef state) {
    String layers = state.property("layers");
    if (layers == null) {
      return 1;
    }
    try {
      return Math.max(1, Integer.parseInt(layers));
    } catch (NumberFormatException ignored) {
      return 1;
    }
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
