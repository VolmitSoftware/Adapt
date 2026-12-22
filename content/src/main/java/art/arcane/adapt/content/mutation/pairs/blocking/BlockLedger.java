package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The blocks an ability has taken from a player's inventory and not yet handed back, saved with the player. A fold
 * pays them back and a block a player breaks is written off, so after a crash whatever the ledger still holds is
 * exactly the blocks the chunk journal removes, and it is paid out once when the player next joins.
 */
final class BlockLedger {
  private static final int MAX_BYTES = 512;
  private final MutationStore.PlayerSlot<List<String>> owed;

  BlockLedger(PairAbility<?> owner) {
    owed = MutationStore.player(owner, "owed", DataCodecs.STRING_LIST, MAX_BYTES);
  }

  /** The solid building block the player carries most of, or null when they carry none. */
  static @Nullable Id pick(PlayerRef player) {
    Map<Id, Integer> counts = new LinkedHashMap<>();
    for (ItemRef stack : player.inventory().contents()) {
      if (usable(stack)) {
        counts.merge(stack.type(), stack.amount(), Integer::sum);
      }
    }
    Id best = null;
    int most = 0;
    for (Map.Entry<Id, Integer> entry : counts.entrySet()) {
      if (entry.getValue() > most) {
        best = entry.getKey();
        most = entry.getValue();
      }
    }
    return best;
  }

  static int carried(PlayerRef player, Id type) {
    int total = 0;
    for (ItemRef stack : player.inventory().contents()) {
      if (stack.type().equals(type) && usable(stack)) {
        total += stack.amount();
      }
    }
    return total;
  }

  private static boolean usable(ItemRef stack) {
    return !stack.isEmpty() && ArchitectBuilds.placedState(stack) != null
        && AdaptApi.platform().host().items().isOccluding(stack.type()) && TempWall.standIn(stack.type()) != null
        && TempWall.standIn(stack.type()).equals(stack.type());
  }

  /** Takes {@code count} of {@code type} out of the inventory and writes it down; false when the player has fewer. */
  boolean take(PlayerRef player, Id type, int count) {
    if (count <= 0 || carried(player, type) < count) {
      return false;
    }
    int taken = player.inventory().removeItem(type, count);
    adjust(player, type, taken);
    return taken == count;
  }

  /** Writes off {@code count} blocks that are gone for good, such as one a player broke out of a stand. */
  void lose(PlayerRef player, Id type, int count) {
    adjust(player, type, -count);
  }

  /** Hands {@code count} back: into the inventory of a living, online player, else onto the ground at {@code site}. */
  void pay(PlayerRef player, Id type, int count, Loc site) {
    if (count <= 0) {
      return;
    }
    adjust(player, type, -count);
    ItemRef refund = AdaptApi.platform().host().items().create(type, count);
    if (player.isOnline() && !player.isDead()) {
      CaughtArrows.give(player, refund);
    } else {
      AdaptApi.scheduler().runAt(site, () -> site.world().dropItem(site.position(), refund));
    }
  }

  /** Pays out everything still written down; for a player who rejoins with no stand of this ability up. */
  int settle(PlayerRef player) {
    Map<Id, Integer> held = read(player);
    int total = 0;
    for (Map.Entry<Id, Integer> entry : held.entrySet()) {
      total += entry.getValue();
      pay(player, entry.getKey(), entry.getValue(), player.location());
    }
    return total;
  }

  /** What the ledger holds for {@code type}. */
  int owed(PlayerRef player, Id type) {
    return read(player).getOrDefault(type, 0);
  }

  private void adjust(PlayerRef player, Id type, int change) {
    Map<Id, Integer> held = read(player);
    int now = Math.max(0, held.getOrDefault(type, 0) + change);
    if (now == 0) {
      held.remove(type);
    } else {
      held.put(type, now);
    }
    if (held.isEmpty()) {
      owed.set(player, null);
      return;
    }
    List<String> lines = new ArrayList<>(held.size());
    for (Map.Entry<Id, Integer> entry : held.entrySet()) {
      lines.add(entry.getKey() + "=" + entry.getValue());
    }
    owed.set(player, lines);
  }

  private Map<Id, Integer> read(PlayerRef player) {
    Map<Id, Integer> held = new LinkedHashMap<>();
    List<String> lines = owed.get(player);
    if (lines == null) {
      return held;
    }
    for (String line : lines) {
      int split = line.lastIndexOf('=');
      Id type = split <= 0 ? null : Id.tryParse(line.substring(0, split));
      if (type != null) {
        held.put(type, Integer.parseInt(line.substring(split + 1)));
      }
    }
    return held;
  }
}
