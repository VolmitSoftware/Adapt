package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.fx.Ease;

/**
 * The ticks of one statue closing round a golem. Plates arrive one by one, the lid hovers, everything pulls out a
 * little and slams onto the golem's footprint. A key at a tick is reached one {@link #STEP} later on the client, so
 * the swap to the cube and the sounds that go with an arrival play a step after their key.
 *
 * @param grow       the ground ring has grown and the lid starts to show
 * @param arrivals   the tick each of the four side plates leaves its far point
 * @param travel     ticks a plate takes from its far point to its gather distance
 * @param commit     the last tick the pack can still be interrupted; the wind-up starts here
 * @param pulled     the wind-up has pulled every plate out
 * @param slam       the plates meet on the cube's faces
 * @param channelled whether the gather waits for the channel to commit
 */
record PackBeats(int grow, int[] arrivals, int travel, int commit, int pulled, int slam, boolean channelled) {
  static final int STEP = 2;
  static final int SQUASH = 2;
  static final int SETTLE = 8;
  static final int LIFT = 4;
  static final int ARC = 10;
  static final int RISE = 12;
  private static final int MIN_CHANNEL = 12;

  /** Stasis 1: a channel of {@code channelTicks}, plates spread over it, committed at its end. */
  static PackBeats channelled(int channelTicks) {
    int commit = Math.max(MIN_CHANNEL, channelTicks);
    int spread = commit - MIN_CHANNEL;
    int[] arrivals = new int[4];
    for (int plate = 0; plate < arrivals.length; plate++) {
      arrivals[plate] = 6 + ((plate * spread) / 3);
    }
    return new PackBeats(4, arrivals, 5, commit, commit + 3, commit + 6, true);
  }

  /** Stasis 2 and 3, and the roster recall: the same shape in half a second, committed from the start. */
  static PackBeats instant() {
    return new PackBeats(2, new int[]{2, 3, 4, 5}, 3, 0, 8, 10, false);
  }

  /** The tick the plates visibly meet and are swapped for the cube. */
  int swap() {
    return slam + STEP;
  }

  /** The tick plate {@code plate} visibly lands at its gather distance. */
  int landed(int plate) {
    return arrivals[plate] + travel + STEP;
  }

  /** Where the gather ends: the channel's commit, or for an instant pack the last arrival. */
  int gathered() {
    return channelled ? commit : arrivals[arrivals.length - 1] + travel;
  }

  /** Where the pull-out starts: the commit, or for an instant pack the end of the gather. */
  int windUp() {
    return channelled ? commit : pulled;
  }

  /** The ground ring's outer radius at {@code tick}: it grows, turns in to the footprint and hands over to the edge ring at the slam. */
  double ring(int tick) {
    if (tick < grow) {
      return 0.9D * Ease.OUT_CUBIC.apply(tick / (double) grow);
    }
    int gathered = gathered();
    if (tick < gathered) {
      return 0.9D - (0.35D * Ease.IN_OUT_SINE.apply((tick - grow) / (double) Math.max(1, gathered - grow)));
    }
    return 0.55D - (0.05D * Ease.SMOOTH.apply((tick - fading()) / (double) (slam - fading())));
  }

  /** Where the ground ring starts to fade out under the slam. */
  int fading() {
    return slam - 3;
  }
}
