package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** The last Burrow shaft each player dug, for as long as it counts as theirs. One instance per ability. */
public final class ShaftLog {
  private final Map<UUID, Entry> shafts = new ConcurrentHashMap<>();

  private record Entry(Burrows.Shaft shaft, long until) {
  }

  public void put(PlayerRef player, Burrows.Shaft shaft, long millis) {
    shafts.put(player.uuid(), new Entry(shaft, System.currentTimeMillis() + millis));
  }

  /** The player's own shaft while it lasts, wherever they stand. */
  @Nullable Burrows.Shaft of(PlayerRef player) {
    Entry entry = shafts.get(player.uuid());
    if (entry == null) {
      return null;
    }
    if (entry.until() < System.currentTimeMillis()) {
      shafts.remove(player.uuid());
      return null;
    }
    return entry.shaft();
  }

  /** The player's own shaft while it lasts and they stand in it. */
  public @Nullable Burrows.Shaft inside(PlayerRef player) {
    Burrows.Shaft shaft = of(player);
    return shaft != null && shaft.holds(player.location()) ? shaft : null;
  }

  public void forget(UUID player) {
    shafts.remove(player);
  }
}
