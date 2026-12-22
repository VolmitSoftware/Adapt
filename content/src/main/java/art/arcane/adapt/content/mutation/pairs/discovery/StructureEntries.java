package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.content.adaptation.discovery.FirstVisits;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Steps into generated structure instances: a structure counts as entered when the player stands in it and was last
 * seen inside it longer ago than the revisit window, or never. Standing inside keeps the time fresh, so lingering never
 * counts twice. One instance is one structure start, told apart by world, structure and the lowest corner of its
 * bounds.
 */
public final class StructureEntries {
  private final Map<UUID, Map<String, Long>> seen;

  /** {@code seen} holds each player's instances and when they last stood in them, such as an ability's player state. */
  public StructureEntries(Map<UUID, Map<String, Long>> seen) {
    this.seen = seen;
  }

  /**
   * Records the structures the player stands in at {@code now}; the first one entered after {@code revisitMillis}
   * away, or null.
   */
  public @Nullable GeneratedStructure entered(PlayerRef player, long now, long revisitMillis) {
    Loc at = player.location();
    WorldRef world = at.world();
    List<GeneratedStructure> around = world == null ? List.of() : FirstVisits.structuresAround(at);
    Map<String, Long> times = seen.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    times.values().removeIf((Long last) -> now - last > revisitMillis);
    GeneratedStructure entered = null;
    for (GeneratedStructure structure : around) {
      Long last = times.put(key(world, structure), now);
      if (entered == null && (last == null || now - last > revisitMillis)) {
        entered = structure;
      }
    }
    return entered;
  }

  private static String key(WorldRef world, GeneratedStructure structure) {
    Box bounds = structure.bounds();
    return world.name() + '|' + structure.structure() + '|' + (long) Math.floor(bounds.minX()) + ','
        + (long) Math.floor(bounds.minY()) + ',' + (long) Math.floor(bounds.minZ());
  }
}
