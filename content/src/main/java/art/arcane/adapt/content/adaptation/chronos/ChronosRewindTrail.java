package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * One player's last few seconds for the modded Rewind: where they stood, where they looked and how much health they
 * had, sampled every few ticks. A sample in another world starts the trail over, and one sample at or before the
 * window's start is kept so the far end is always a full window back once the trail is that old.
 */
public final class ChronosRewindTrail {
  private final ArrayDeque<Sample> samples = new ArrayDeque<>();

  public record Sample(long at, String world, double x, double y, double z, float yaw, float pitch, double health) {
    public Vec3 position() {
      return new Vec3(x, y, z);
    }
  }

  /** Adds {@code sample} and drops what lies more than {@code windowMillis} behind it. */
  public void record(Sample sample, long windowMillis) {
    Sample last = samples.peekLast();
    if (last != null && (!last.world().equals(sample.world()) || sample.at() < last.at())) {
      samples.clear();
    }
    samples.addLast(sample);
    long start = sample.at() - Math.max(0L, windowMillis);
    while (samples.size() > 1) {
      Iterator<Sample> iterator = samples.iterator();
      iterator.next();
      if (iterator.next().at() > start) {
        break;
      }
      samples.removeFirst();
    }
  }

  /** Only active marks record movement. Keep enough detail for turns without retaining every move packet. */
  void recordStep(Loc at, long now) {
    Sample previous = samples.peekLast();
    String world = at.world().key().toString();
    if (previous != null && previous.world().equals(world) && previous.position().distance(at.position()) < 0.3) {
      return;
    }
    record(new Sample(now, world, at.x(), at.y(), at.z(), at.yaw(), at.pitch(), 0), 10000L);
    if (samples.size() > 128) {
      samples.removeFirst();
    }
  }

  List<Sample> history() {
    return List.copyOf(samples);
  }

  public void clear() {
    samples.clear();
  }

  public int size() {
    return samples.size();
  }

  /** Where the rewind ends: the oldest sample kept, or null without one. */
  public @Nullable Sample oldest() {
    return samples.peekFirst();
  }

  /**
   * The way back from {@code from} to the oldest sample as {@code points} positions spaced evenly in time: the first
   * is {@code from}, the last the oldest sample. Empty when fewer than one sample is kept or {@code points} is below 2.
   */
  public List<Vec3> reversePath(Vec3 from, long now, int points) {
    Sample oldest = samples.peekFirst();
    if (oldest == null || points < 2) {
      return List.of();
    }
    List<Sample> forward = new ArrayList<>(samples);
    long start = oldest.at();
    long end = Math.max(start, now);
    List<Vec3> path = new ArrayList<>(points);
    path.add(from);
    for (int index = 1; index < points - 1; index++) {
      long time = end - (long) ((end - start) * ((double) index / (points - 1)));
      path.add(positionAt(forward, from, now, time));
    }
    path.add(oldest.position());
    return List.copyOf(path);
  }

  /** The position at {@code time}, between the samples on either side, or toward {@code from} after the newest. */
  private static Vec3 positionAt(List<Sample> forward, Vec3 from, long now, long time) {
    Sample before = forward.get(0);
    for (int index = 1; index < forward.size(); index++) {
      Sample after = forward.get(index);
      if (after.at() >= time) {
        return lerp(before.position(), after.position(), share(before.at(), after.at(), time));
      }
      before = after;
    }
    return lerp(before.position(), from, share(before.at(), now, time));
  }

  private static double share(long start, long end, long time) {
    return end <= start ? 1D : Math.max(0D, Math.min(1D, (double) (time - start) / (end - start)));
  }

  private static Vec3 lerp(Vec3 a, Vec3 b, double t) {
    return new Vec3(a.x() + (b.x() - a.x()) * t, a.y() + (b.y() - a.y()) * t, a.z() + (b.z() - a.z()) * t);
  }
}
