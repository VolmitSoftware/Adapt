package art.arcane.adapt.api.declare;

import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * Where a cue's client side comes from. A cue that needs registered content is not sent to a client on a platform
 * without it; its fallback runs there.
 */
@ApiStatus.Experimental
public record CueSource(Kind kind, boolean needsRegisteredContent) {
  public enum Kind {
    /** A definition file under {@code assets/<namespace>/adapt_fx/cues/}. */
    DATA,
    /** A renderer the client mod registers in code. */
    RENDERER
  }

  public CueSource {
    Objects.requireNonNull(kind, "kind");
  }

  public static CueSource data() {
    return new CueSource(Kind.DATA, false);
  }

  public static CueSource renderer() {
    return new CueSource(Kind.RENDERER, false);
  }

  public CueSource registered() {
    return new CueSource(kind, true);
  }
}
