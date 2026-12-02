package art.arcane.adapt.api.client;

import org.jetbrains.annotations.ApiStatus;

/** What a player's Adapt client mod can do, as negotiated at join. */
@ApiStatus.Experimental
public enum ClientFeature {
  FX_SHAPES, FX_CUES, MARKS, MOTION, HOLDS, WORLD_UI, BINDINGS, GRAVITY
}
