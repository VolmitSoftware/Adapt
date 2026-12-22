package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A structure built from blood: rows of temporary cells that rise bottom row first, stand for a while, and sink top row
 * first so anyone on top steps down a block at a time. Nobody can break a cell, and none drops anything. One structure
 * per player; raising another lets the old one go.
 */
final class BloodBuild {
  private final TemporaryTerrain terrain;
  private final Map<UUID, Standing> stands;

  /** One row of the structure: the cells it lays and how many ticks after the raise it starts. */
  record Row(List<TemporaryTerrain.BlockChange> changes, int startTick) {
  }

  /** The leases of one raised structure and the moment its last row is gone. */
  static final class Standing {
    private final List<TemporaryTerrain.Lease> leases = new CopyOnWriteArrayList<>();
    private volatile long fallsAt;

    boolean live() {
      for (TemporaryTerrain.Lease lease : leases) {
        if (lease.live()) {
          return true;
        }
      }
      return false;
    }
  }

  BloodBuild(PairAbility<?> owner, String journalKey, Map<UUID, Standing> stands) {
    this.terrain = new TemporaryTerrain(owner, journalKey);
    this.stands = stands;
  }

  void start() {
    terrain.start();
  }

  void stop() {
    for (Standing stand : List.copyOf(stands.values())) {
      release(stand);
    }
    stands.clear();
    terrain.stop();
  }

  boolean owns(BlockRef block) {
    return terrain.owns(block);
  }

  /** Cancels a break of a cell, so nothing a player or an ability digs with can take it. */
  void guard(BlockBreakEvent e) {
    if (terrain.owns(e.block())) {
      e.setCancelled(true);
    }
  }

  /** Whether the player has a structure standing, or still sinking. */
  boolean standing(UUID player) {
    Standing stand = stands.get(player);
    return stand != null && stand.live();
  }

  /** Millisecond the player's structure is fully gone, 0 when none stands. */
  long fallsAt(UUID player) {
    Standing stand = stands.get(player);
    return stand == null ? 0L : stand.fallsAt;
  }

  void release(UUID player) {
    Standing stand = stands.remove(player);
    if (stand != null) {
      release(stand);
    }
  }

  private static void release(Standing stand) {
    for (TemporaryTerrain.Lease lease : stand.leases) {
      lease.release();
    }
  }

  /**
   * Lays {@code rows}, bottom row first, each at its start tick; the structure stands {@code standTicks}, then the top
   * row goes and one more every {@code sinkTicksPerRow}. Returns the structure, or null when {@code rows} is empty.
   */
  Standing raise(PlayerRef player, List<Row> rows, TemporaryTerrain.Rules rules, int standTicks, int sinkTicksPerRow) {
    if (rows.isEmpty()) {
      return null;
    }
    release(player.uuid());
    Standing stand = new Standing();
    stands.put(player.uuid(), stand);
    int count = rows.size();
    int last = 0;
    for (int index = 0; index < count; index++) {
      Row row = rows.get(index);
      int fall = standTicks + ((count - 1 - index) * sinkTicksPerRow);
      last = Math.max(last, fall);
      int life = Math.max(1, fall - row.startTick());
      Runnable lay = () -> {
        if (stands.get(player.uuid()) != stand) {
          return;
        }
        TemporaryTerrain.Lease lease = terrain.place(player, row.changes(), life, rules);
        if (lease != null) {
          stand.leases.add(lease);
        }
      };
      if (row.startTick() <= 0) {
        lay.run();
      } else {
        Loc at = row.changes().get(0).block().location();
        AdaptApi.scheduler().runAt(at, lay, row.startTick());
      }
    }
    stand.fallsAt = AdaptApi.clock().millis() + (last * 50L);
    Loc anchor = rows.get(0).changes().get(0).block().location();
    AdaptApi.scheduler().runAt(anchor, () -> stands.remove(player.uuid(), stand), last + 2L);
    return stand;
  }
}
