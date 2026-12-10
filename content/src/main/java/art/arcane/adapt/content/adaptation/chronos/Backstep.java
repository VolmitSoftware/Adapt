package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** The Mastery of Rewind, Instant Recall and Pocket Watch: a press soon after a rewind goes back where it started. */
public final class Backstep {
  public static final Id ID = Id.adapt("chronos/backstep");
  public static final List<Id> MEMBERS = List.of(ChronosRewind.ID, ChronosInstantRecall.ID, ChronosPocketWatch.ID);

  private Backstep() {
  }

  /** Where a rewind from {@code departure} lets {@code p} step back to, and until when; null without the Mastery. */
  static @Nullable Way after(ChronosRewind rewind, PlayerRef p, Loc departure) {
    return rewind.mastery(p, ID) ? new Way(departure, System.currentTimeMillis() + rewind.getBackstepWindowMillis()) : null;
  }

  /** The spot a rewind left from, open to a step back until {@code until}. */
  record Way(Loc departure, long until) {
    boolean open(long now) {
      return until > now;
    }
  }
}
