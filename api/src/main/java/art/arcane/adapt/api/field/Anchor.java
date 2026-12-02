package art.arcane.adapt.api.field;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;

import java.util.Optional;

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

  /** The item the anchor carries, read back from its chunk after a restart. */
  default Optional<ItemRef> item() {
    return Optional.empty();
  }
}
