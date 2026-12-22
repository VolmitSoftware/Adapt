package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Home Guard's rebuild budget per guard spot, kept in the spot's chunk so a guard whose owner is away spends it too.
 * Entries read {@code x,y,z,windowStart,used}.
 */
final class HomeGuardBudget {
  private static final String SEPARATOR = ",";
  private static final int FIELDS = 5;

  private final MutationStore.ChunkSlot<List<String>> slot;

  HomeGuardBudget(PairAbility<?> owner) {
    slot = MutationStore.chunk(owner, "budget", DataCodecs.STRING_LIST, 2048);
  }

  /** Spends up to {@code want} of the spot's {@code budget} blocks per {@code window}; the count it may rebuild. */
  int spend(Loc spot, int want, int budget, long window) {
    WorldRef world = spot.world();
    int cx = spot.blockX() >> 4;
    int cz = spot.blockZ() >> 4;
    if (want <= 0 || !world.isChunkLoaded(cx, cz)) {
      return 0;
    }
    String at = spot.blockX() + SEPARATOR + spot.blockY() + SEPARATOR + spot.blockZ() + SEPARATOR;
    long now = AdaptApi.clock().millis();
    List<String> stored = slot.get(world, cx, cz);
    List<String> lines = stored == null ? new ArrayList<>() : new ArrayList<>(stored);
    long start = now;
    int used = 0;
    for (Iterator<String> it = lines.iterator(); it.hasNext(); ) {
      String line = it.next();
      if (!line.startsWith(at)) {
        continue;
      }
      it.remove();
      String[] parts = line.split(SEPARATOR);
      try {
        if (parts.length == FIELDS && now - Long.parseLong(parts[3]) < window) {
          start = Long.parseLong(parts[3]);
          used = Integer.parseInt(parts[4]);
        }
      } catch (NumberFormatException malformed) {
        AdaptApi.log().verbose("Home Guard reset a malformed rebuild budget");
      }
    }
    int allowed = Math.min(want, Math.max(0, budget - used));
    lines.add(at + start + SEPARATOR + (used + allowed));
    return slot.set(world, cx, cz, lines) ? allowed : 0;
  }
}
