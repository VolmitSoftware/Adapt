package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Recent points of one path, a player's walk or one projectile's flight, kept in memory only. A point closer than
 * {@code spacing} to the last one is skipped, the oldest point goes once {@code capacity} are held, and {@link #gap}
 * marks a break the path must not be replayed across (a teleport, a world change, a mount). Not thread safe: keep one
 * log on the thread of the entity it follows.
 */
public final class PathLog {
  private final Loc[] points;
  private final boolean[] gapBefore;
  private final double spacingSquared;
  private int head;
  private int size;
  private boolean gapPending;

  public PathLog(int capacity, double spacing) {
    if (capacity <= 0) {
      throw new IllegalArgumentException("capacity must be positive");
    }
    points = new Loc[capacity];
    gapBefore = new boolean[capacity];
    spacingSquared = Math.max(0D, spacing) * Math.max(0D, spacing);
  }

  /** Records {@code at} unless it is within the spacing of the last point; another world starts after a gap. */
  public void add(Loc at) {
    Loc last = last();
    if (last != null && !gapPending) {
      if (!last.sameWorld(at)) {
        gapPending = true;
      } else if (last.distanceSquared(at) < spacingSquared) {
        return;
      }
    }
    int slot = (head + size) % points.length;
    if (size == points.length) {
      head = (head + 1) % points.length;
    } else {
      size++;
    }
    points[slot] = at;
    gapBefore[slot] = gapPending && last != null;
    gapPending = false;
  }

  /** Breaks the path here: the next point starts a new stretch. */
  public void gap() {
    gapPending = true;
  }

  /** The newest stretch, newest point first, at most {@code maxPoints}; it stops at the latest gap. */
  public List<Loc> reversed(int maxPoints) {
    List<Loc> found = new ArrayList<>();
    if (gapPending) {
      return found;
    }
    for (int i = size - 1; i >= 0 && found.size() < maxPoints; i--) {
      int slot = (head + i) % points.length;
      found.add(points[slot]);
      if (gapBefore[slot]) {
        break;
      }
    }
    return found;
  }

  public void clear() {
    Arrays.fill(points, null);
    Arrays.fill(gapBefore, false);
    head = 0;
    size = 0;
    gapPending = false;
  }

  private @Nullable Loc last() {
    return size == 0 ? null : points[(head + size - 1) % points.length];
  }
}
