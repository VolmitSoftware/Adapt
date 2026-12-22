package art.arcane.adapt.api.field;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;

/** A placed cue host. */
@ApiStatus.Experimental
public interface Anchor {
  Loc location();

  boolean active();

  /** The key the anchor was placed under. */
  default String key() {
    return "";
  }

  void update(FxArgs args);

  void remove();
}
