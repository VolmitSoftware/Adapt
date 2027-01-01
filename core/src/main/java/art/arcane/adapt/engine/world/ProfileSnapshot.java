package art.arcane.adapt.engine.world;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * A player profile as it stood at one moment. Its JSON text is written once, by the first thread that asks for it, so
 * a snapshot replaced before that costs no text at all.
 */
public final class ProfileSnapshot {
  private Supplier<String> encoder;
  private String json;

  private ProfileSnapshot(Supplier<String> encoder, String json) {
    this.encoder = encoder;
    this.json = json;
  }

  public static ProfileSnapshot of(String json) {
    return new ProfileSnapshot(null, Objects.requireNonNull(json));
  }

  /** The encoder may run on any thread, so it must hold nothing that can still change. */
  static ProfileSnapshot deferred(Supplier<String> encoder) {
    return new ProfileSnapshot(Objects.requireNonNull(encoder), null);
  }

  public synchronized String json() {
    if (json == null) {
      json = Objects.requireNonNull(encoder.get());
      encoder = null;
    }
    return json;
  }

  @Override
  public boolean equals(Object other) {
    return this == other || (other instanceof ProfileSnapshot snapshot && json().equals(snapshot.json()));
  }

  @Override
  public int hashCode() {
    return json().hashCode();
  }
}
