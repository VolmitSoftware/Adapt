package art.arcane.adapt.content.fx.ceremony;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Transform;

/**
 * One figure of a ceremony: a few display parts and where each one stands at every tick of the timeline, in the
 * player's frame (+z ahead, +y up, centred on their feet). Poses are pure functions of the tick, so a motif is data a
 * test can walk; every part must have shrunk to nothing by {@link Stage#LENGTH}.
 */
public interface Motif {
  /** Parts the motif spawns. */
  int parts();

  /** The block or item part {@code part} shows. */
  Id look(int part);

  /** Whether part {@code part} is an item display rather than a block display. */
  boolean item(int part);

  /** Where part {@code part} stands at {@code tick}, from 0 to {@link Stage#LENGTH}. */
  Transform pose(int part, int tick);

  /** Ticks between pose updates; each update eases over the whole step. */
  default int step() {
    return 3;
  }
}
