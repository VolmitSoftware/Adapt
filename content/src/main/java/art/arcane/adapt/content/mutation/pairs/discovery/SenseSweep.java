package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.discovery.DiscoverySixthSense;
import art.arcane.adapt.content.adaptation.discovery.StructureSense;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Sixth Sense's structure sweep for one ability, keeping every structure each player's last sweep found. */
public final class SenseSweep {
  /** How far a player may move before a kept sweep starts over, in blocks. */
  private static final double KEEP_BLOCKS = 48D;
  private final StructureSense sense = new StructureSense();
  private final Map<UUID, Kept> kept = new ConcurrentHashMap<>();
  private final Map<UUID, List<StructureSense.Sensed>> found = new ConcurrentHashMap<>();

  /** Starts a sweep of {@code types} within {@code range} of the player, dropping what the last one found. */
  public void begin(PlayerRef player, double range, List<Id> types) {
    List<StructureSense.Sensed> list = new CopyOnWriteArrayList<>();
    found.put(player.uuid(), list);
    sense.begin(player, player.location(), range, types, list::add);
  }

  /** {@link #begin}, but a sweep of the same range begun near here goes on, so the next look reaches farther out. */
  public void keep(PlayerRef player, double range, List<Id> types) {
    Loc at = player.location();
    Kept last = kept.get(player.uuid());
    if (last != null && last.range() == range && last.from().sameWorld(at)
        && last.from().distanceSquared(at) <= KEEP_BLOCKS * KEEP_BLOCKS) {
      return;
    }
    kept.put(player.uuid(), new Kept(at, range));
    begin(player, range, types);
  }

  public void tick() {
    sense.tick();
  }

  public boolean busy() {
    return sense.hasWork() || sense.hasSweeps();
  }

  public boolean running(PlayerRef player) {
    return sense.running(player.uuid(), player.world().uid());
  }

  /** What the player's last sweep found in their world so far, nearest first, at most {@code limit}. */
  public List<StructureSense.Sensed> nearest(PlayerRef player, int limit) {
    List<StructureSense.Sensed> list = found.get(player.uuid());
    if (list == null || list.isEmpty()) {
      return List.of();
    }
    Loc at = player.location();
    List<StructureSense.Sensed> sorted = new ArrayList<>();
    for (StructureSense.Sensed sensed : list) {
      if (sensed.worldId().equals(at.world().uid())) {
        sorted.add(sensed);
      }
    }
    sorted.sort(Comparator.comparingDouble((StructureSense.Sensed sensed) -> horizontalSquared(at, sensed)));
    return sorted.size() > limit ? List.copyOf(sorted.subList(0, limit)) : sorted;
  }

  /** Shows a found structure as Sixth Sense does: its name, direction and distance, and a short line towards it. */
  public static void show(Adaptation<?> owner, PlayerRef player, String key, StructureSense.Sensed sensed, int ticks) {
    Loc at = player.location();
    double dx = sensed.x() - at.x();
    double dz = sensed.z() - at.z();
    double distance = Math.sqrt((dx * dx) + (dz * dz));
    if (distance < 1D) {
      return;
    }
    HudStatus.ambient(player, owner, Text.key("adapt.discovery.sixth_sense.hud")
        .withMarkup("symbol", TextFormat.AQUA + sensed.symbol())
        .withMarkup("structure", TextFormat.WHITE + sensed.name())
        .withMarkup("direction", TextFormat.YELLOW + DiscoverySixthSense.compassDirection(dx, dz))
        .withMarkup("distance", TextFormat.GRAY + String.valueOf(Math.round(distance))).resolve());
    DiscoverySixthSense.pointTowards(owner, player, key, dx / distance, dz / distance, distance, ticks);
  }

  public void forget(UUID playerId) {
    sense.cancel(playerId);
    found.remove(playerId);
    kept.remove(playerId);
  }

  public void close() {
    sense.close();
    found.clear();
    kept.clear();
  }

  private static double horizontalSquared(Loc at, StructureSense.Sensed sensed) {
    double dx = sensed.x() - at.x();
    double dz = sensed.z() - at.z();
    return (dx * dx) + (dz * dz);
  }

  /** Where and how far a kept sweep was begun. */
  private record Kept(Loc from, double range) {
  }
}
