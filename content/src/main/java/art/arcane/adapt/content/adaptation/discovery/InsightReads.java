package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which creatures each player has read: a look held on one creature through Insight's line of sight for the hold
 * time is a read. Fed by Discovery's gaze tick; entries expire and are cleared on quit and death.
 */
public final class InsightReads {
  static final int MAX_READS = 16;
  static final long MAX_AGE_MILLIS = 120_000L;
  private static final Map<UUID, Held> HELD = new ConcurrentHashMap<>();
  private static final Map<UUID, Deque<Read>> READS = new ConcurrentHashMap<>();

  private InsightReads() {
  }

  /**
   * One gaze sample: the creature the player looks at now, or null. A look kept on the same creature for
   * {@code holdMillis} becomes one read; looking away starts over.
   */
  public static void observe(PlayerRef player, @Nullable LivingRef target, long now, long holdMillis) {
    UUID playerId = player.uuid();
    if (target == null || !target.isValid() || target.isDead()) {
      HELD.remove(playerId);
      return;
    }
    Held held = HELD.get(playerId);
    if (held == null || !held.target().uuid().equals(target.uuid())) {
      HELD.put(playerId, new Held(target, now, false));
      return;
    }
    if (held.read() || now - held.since() < holdMillis) {
      return;
    }
    HELD.put(playerId, new Held(target, held.since(), true));
    Deque<Read> reads = READS.computeIfAbsent(playerId, (UUID id) -> new ArrayDeque<>());
    synchronized (reads) {
      reads.removeIf((Read read) -> read.target().uuid().equals(target.uuid()) || now - read.at() > MAX_AGE_MILLIS);
      reads.addFirst(new Read(target, now));
      while (reads.size() > MAX_READS) {
        reads.removeLast();
      }
    }
  }

  /** Whether the player finished a read of {@code target} within the last {@code windowMillis}. */
  public static boolean readWithin(PlayerRef player, LivingRef target, long windowMillis) {
    Deque<Read> reads = READS.get(player.uuid());
    if (reads == null) {
      return false;
    }
    long now = AdaptApi.clock().millis();
    synchronized (reads) {
      for (Read read : reads) {
        if (read.target().uuid().equals(target.uuid())) {
          return now - read.at() <= windowMillis;
        }
      }
    }
    return false;
  }

  /** Live creatures the player read within the last {@code windowMillis}, newest first. */
  public static List<LivingRef> recent(PlayerRef player, long windowMillis) {
    Deque<Read> reads = READS.get(player.uuid());
    if (reads == null) {
      return List.of();
    }
    long now = AdaptApi.clock().millis();
    List<LivingRef> recent = new ArrayList<>();
    Set<UUID> seen = new HashSet<>();
    synchronized (reads) {
      Iterator<Read> iterator = reads.iterator();
      while (iterator.hasNext()) {
        Read read = iterator.next();
        if (now - read.at() > windowMillis) {
          break;
        }
        LivingRef target = read.target();
        if (target.isValid() && !target.isDead() && seen.add(target.uuid())) {
          recent.add(target);
        }
      }
    }
    return recent;
  }

  /** Drops what the player held and read. */
  public static void forget(UUID player) {
    HELD.remove(player);
    READS.remove(player);
  }

  private record Held(LivingRef target, long since, boolean read) {
  }

  private record Read(LivingRef target, long at) {
  }
}
