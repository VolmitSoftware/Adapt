package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Stone Skin tier a miner keeps for a while after mining natural stone, so the abilities that spend Stone Skin
 * still find it once the hidden Resistance has run out. One pool per player: a spend empties it for every ability.
 */
final class StoneSkinBank {
  private static final Map<UUID, Banked> BANK = new ConcurrentHashMap<>();
  private static final Set<UUID> PENDING = ConcurrentHashMap.newKeySet();

  private StoneSkinBank() {
  }

  /**
   * Banks the miner's Stone Skin tier one tick after this break, once Stone Skin has answered it, when the break is a
   * real one of natural stone or deepslate with a pickaxe. Several abilities may report the same break; it is read
   * once.
   */
  static void record(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || e.isCancelled() || !PickaxeSignals.boreStone(e.block().type())
        || !ItemKinds.isPickaxe(player.inventory().mainHand()) || Mutations.farmed(e.block())
        || !PENDING.add(player.uuid())) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      PENDING.remove(player.uuid());
      int tier = PickaxeSignals.stoneSkinStacks(player);
      if (tier > 0) {
        long now = System.currentTimeMillis();
        BANK.merge(player.uuid(), new Banked(tier, now, tier, now), Banked::after);
      }
    }, 1);
  }

  /** The highest tier banked within the last {@code bankMillis}; 0 when none. */
  static int tier(PlayerRef player, long bankMillis) {
    Banked banked = BANK.get(player.uuid());
    if (banked == null) {
      return 0;
    }
    long now = System.currentTimeMillis();
    if (now - banked.bestAt() <= bankMillis) {
      return banked.best();
    }
    return now - banked.lastAt() <= bankMillis ? banked.last() : 0;
  }

  /** Empties the player's bank, as spending it does. */
  static void clear(PlayerRef player) {
    BANK.remove(player.uuid());
  }

  static void forget(UUID player) {
    BANK.remove(player);
    PENDING.remove(player);
  }

  static void reset() {
    BANK.clear();
    PENDING.clear();
  }

  /** The highest tier read and when, and the latest read, which outlasts a higher tier that has aged out. */
  private record Banked(int best, long bestAt, int last, long lastAt) {
    Banked after(Banked fresh) {
      return fresh.best() >= best ? fresh : new Banked(best, bestAt, fresh.last(), fresh.lastAt());
    }
  }
}
