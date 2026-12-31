package art.arcane.adapt.platform.event;

import org.jetbrains.annotations.ApiStatus;

/** A component handler that never receives a synthetic protection probe. */
@ApiStatus.Internal
@FunctionalInterface
public interface GameplayListener extends EventListener<AdaptEvent> {
}
