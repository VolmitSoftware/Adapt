package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.Nullable;

/**
 * The Earth a mutated Unarmed player stores by digging soft ground, shared by Earth Clap (spends it on damage) and Sod
 * Skin (spends it on armor). It lives in the first ability's player slot, so splitting the mutation wipes it.
 */
final class EarthStore {
  private static final int MAX_BYTES = 4;
  private static volatile @Nullable MutationStore.PlayerSlot<Integer> slot;

  private EarthStore() {
  }

  /** Opens the slot under {@code owner}; the owner is the ability that fills it. */
  static void attach(PairAbility<?> owner) {
    slot = MutationStore.player(owner, "earth", DataCodecs.INT, MAX_BYTES);
  }

  static void detach() {
    slot = null;
  }

  static int get(PlayerRef player) {
    MutationStore.PlayerSlot<Integer> open = slot;
    Integer stored = open == null ? null : open.get(player);
    return stored == null ? 0 : Math.max(0, stored);
  }

  /** Adds up to {@code amount} without passing {@code cap}; the Earth actually added. */
  static int add(PlayerRef player, int amount, int cap) {
    MutationStore.PlayerSlot<Integer> open = slot;
    int held = get(player);
    int gained = Math.max(0, Math.min(amount, cap - held));
    if (open != null && gained > 0 && open.set(player, held + gained)) {
      return gained;
    }
    return 0;
  }

  /** Takes up to {@code amount}; the Earth actually taken. */
  static int spend(PlayerRef player, int amount) {
    MutationStore.PlayerSlot<Integer> open = slot;
    int held = get(player);
    int taken = Math.max(0, Math.min(amount, held));
    if (open != null && taken > 0) {
      open.set(player, held - taken);
      return taken;
    }
    return 0;
  }
}
