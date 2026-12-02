package art.arcane.adapt.api.fx;

import org.jetbrains.annotations.ApiStatus;

/** A cue that follows an entity until ended: a trail, aura, tether or hold. Ends by itself when the entity is gone. */
@ApiStatus.Experimental
public interface FxAttach {
  /** An attachment that was never shown; every call does nothing. */
  FxAttach NONE = new FxAttach() {
    @Override
    public void update(FxArgs args) {
    }

    @Override
    public void end() {
    }

    @Override
    public boolean active() {
      return false;
    }
  };

  void update(FxArgs args);

  void end();

  boolean active();
}
