package art.arcane.adapt.content.adaptation.golemancy;


import java.util.concurrent.CompletionStage;

/**
 * What players see while Stasis packs a golem. The pack itself never waits on it except for {@link #sealed}, which
 * always completes, and {@link #packed} hands the item over through {@code deliver} on every path.
 */
interface PackShow {
  /** Starts the anticipation and the gather. */
  void start();

  /** The channel has committed: the plates wind up and slam. */
  void commit();

  /** Completes once the golem is hidden in the closed statue, or at once when nothing is shown. */
  CompletionStage<Void> sealed();

  /** The gather was interrupted: the plates fall away from the golem. */
  void abort();

  /** The golem is packed: carry it to the owner and run {@code deliver} as it arrives. */
  void packed(Runnable deliver);

  /** The pack failed after the commit: the statue falls open round the restored golem. */
  void failed();
}
