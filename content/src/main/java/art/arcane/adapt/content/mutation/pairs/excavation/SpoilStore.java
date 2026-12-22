package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * What the Spoil Satchel holds for a player: one count per soil type, kept in the player's own data so it survives
 * death, logout and the loss of the ability. Every entry point filters by {@link #TYPES}, so nothing else can be stored.
 * Counts move in single writes: a deposit or a take either happens in full or not at all.
 */
final class SpoilStore {
  static final List<Id> TYPES = List.of(Id.minecraft("dirt"), Id.minecraft("coarse_dirt"), Id.minecraft("sand"),
      Id.minecraft("red_sand"), Id.minecraft("gravel"), Id.minecraft("clay_ball"), Id.minecraft("mud"),
      Id.minecraft("soul_soil"));
  private static final DataKey<int[]> KEY = DataKey.adapt("excavation/spoil_satchel", DataCodecs.INT_ARRAY);

  private SpoilStore() {
  }

  /** The slot of {@code type}, or -1 when the satchel does not take it. */
  static int slot(Id type) {
    return TYPES.indexOf(type);
  }

  static boolean accepts(Id type) {
    return slot(type) >= 0;
  }

  /** A copy of the player's counts, one per {@link #TYPES} entry. */
  static int[] counts(PlayerRef player) {
    int[] stored = player.data().get(KEY);
    int[] counts = new int[TYPES.size()];
    if (stored != null) {
      System.arraycopy(stored, 0, counts, 0, Math.min(stored.length, counts.length));
    }
    return counts;
  }

  static int count(PlayerRef player, Id type) {
    int slot = slot(type);
    return slot < 0 ? 0 : counts(player)[slot];
  }

  static int total(PlayerRef player) {
    int total = 0;
    for (int count : counts(player)) {
      total += count;
    }
    return total;
  }

  /** Stores up to {@code amount} of {@code type} while the total stays within {@code capacity}; returns how many went in. */
  static synchronized int deposit(PlayerRef player, Id type, int amount, int capacity) {
    int slot = slot(type);
    if (slot < 0 || amount <= 0) {
      return 0;
    }
    int[] counts = counts(player);
    int room = Math.max(0, capacity - total(counts));
    int taken = Math.min(room, amount);
    if (taken <= 0) {
      return 0;
    }
    counts[slot] += taken;
    player.data().set(KEY, counts);
    return taken;
  }

  /** Removes up to {@code amount} of {@code type}; returns how many came out. */
  static synchronized int withdraw(PlayerRef player, Id type, int amount) {
    int slot = slot(type);
    if (slot < 0 || amount <= 0) {
      return 0;
    }
    int[] counts = counts(player);
    int taken = Math.min(counts[slot], amount);
    if (taken <= 0) {
      return 0;
    }
    counts[slot] -= taken;
    player.data().set(KEY, counts);
    return taken;
  }

  /** Removes {@code amount} of spoil of any type, soil first, all or nothing; true when it was there. */
  static synchronized boolean spend(PlayerRef player, int amount) {
    if (amount <= 0) {
      return true;
    }
    int[] counts = counts(player);
    if (total(counts) < amount) {
      return false;
    }
    int left = amount;
    for (int slot = 0; slot < counts.length && left > 0; slot++) {
      int taken = Math.min(counts[slot], left);
      counts[slot] -= taken;
      left -= taken;
    }
    player.data().set(KEY, counts);
    return true;
  }

  /** Puts {@code amount} back as dirt, ignoring capacity: a refund is never refused. */
  static synchronized void refund(PlayerRef player, int amount) {
    if (amount <= 0) {
      return;
    }
    int[] counts = counts(player);
    counts[0] += amount;
    player.data().set(KEY, counts);
  }

  private static int total(int[] counts) {
    int total = 0;
    for (int count : counts) {
      total += count;
    }
    return total;
  }
}
