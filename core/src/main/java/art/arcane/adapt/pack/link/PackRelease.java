package art.arcane.adapt.pack.link;

import java.util.Objects;

/**
 * The released Adapt pack ({@code pack.releaseUrl}): players download it from there while the server publishes the copy
 * it fetched from that address ({@link #serve}) and no player has failed to download that copy before anyone loaded it
 * from there. The first such failure moves delivery of that copy to the server's own host and asks for a new fetch.
 * Thread-safe.
 */
public final class PackRelease {
  private final String url;
  private final Runnable failed;
  private String sha1Hex;
  private String failedSha1Hex;
  private boolean loaded;

  public PackRelease(String url, Runnable failed) {
    this.url = Objects.requireNonNull(url, "url");
    this.failed = Objects.requireNonNull(failed, "failed");
  }

  public String url() {
    return url;
  }

  /** Records that the server publishes the fetched copy with hash {@code sha1Hex}; null while it publishes another pack. */
  public synchronized void serve(String sha1Hex) {
    if (!Objects.equals(this.sha1Hex, sha1Hex)) {
      loaded = false;
    }
    this.sha1Hex = sha1Hex;
  }

  /** True when players should download {@code artifact} from the release. */
  public synchronized boolean serves(PackArtifact artifact) {
    return artifact != null && artifact.sha1Hex().equals(sha1Hex) && !sha1Hex.equals(failedSha1Hex);
  }

  /**
   * Takes a client report on {@code artifact}. Returns true when it ends release delivery: a failed download while
   * players get the release and none has loaded it from there yet. A load proves the release reachable, so later
   * failures are the player's own.
   */
  public boolean report(PackArtifact artifact, PackState state) {
    synchronized (this) {
      if (!serves(artifact)) {
        return false;
      }
      if (state == PackState.LOADED) {
        loaded = true;
      }
      if (state != PackState.DOWNLOAD_FAILED || loaded) {
        return false;
      }
      failedSha1Hex = sha1Hex;
    }
    failed.run();
    return true;
  }
}
