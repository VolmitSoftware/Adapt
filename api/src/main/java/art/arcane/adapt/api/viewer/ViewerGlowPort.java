package art.arcane.adapt.api.viewer;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.internal.Presentation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.viewer.GlowColor;
import org.jetbrains.annotations.ApiStatus;

import java.util.UUID;

/**
 * Glow outlines only one player sees, stacked in {@link GlowLayer}s. Call it from the thread that owns the viewer.
 */
@ApiStatus.Experimental
public interface ViewerGlowPort {
  /** The running core's glow: the platform's own when it installs one, else Adapt's fallback on the viewer host. */
  static ViewerGlowPort current() {
    return Presentation.port(ViewerGlowPort.class, Engine.bridge().viewers().glow());
  }

  /** False when the platform cannot send private glow; every other call then does nothing and reports false. */
  boolean isAvailable();

  /** Colours {@code entity} for {@code viewer} in {@code layer}, replacing that layer's earlier colour. */
  boolean set(GlowLayer layer, EntityRef entity, PlayerRef viewer, GlowColor color);

  /**
   * As {@link #set(GlowLayer, EntityRef, PlayerRef, GlowColor)} with an exact colour, for a viewer whose client draws
   * its own outlines; other viewers get the nearest of the 16 glow colours.
   */
  default boolean set(GlowLayer layer, EntityRef entity, PlayerRef viewer, Rgb color) {
    return set(layer, entity, viewer, NearestGlow.of(color));
  }

  /**
   * Colours {@code entity} for {@code viewer} alone for {@code ticks}, then lifts it, with the exact colour where the
   * viewer's client draws its own outlines. This is the private way to mark a target: it never falls back to the
   * public Glowing effect. Marking the same target again before the end moves the end out; the earlier timer then
   * does nothing. False, with nothing left set, when the port cannot glow, {@code ticks} is not positive or the end
   * cannot be scheduled.
   */
  default boolean setFor(GlowLayer layer, EntityRef entity, PlayerRef viewer, Rgb color, int ticks) {
    if (ticks <= 0 || !isAvailable() || !set(layer, entity, viewer, color)) {
      return false;
    }
    UUID target = entity.uuid();
    int runtimeId = entity.entityId();
    UUID viewerId = viewer.uuid();
    long lease = GlowLeases.renew(layer, target, viewerId);
    Runnable end = () -> {
      if (GlowLeases.expire(layer, target, viewerId, lease)) {
        unset(layer, target, runtimeId, viewer);
      }
    };
    if (!AdaptApi.scheduler().runEntity(viewer, end, ticks)) {
      end.run();
      return false;
    }
    return true;
  }

  /** Removes {@code layer}'s colour from {@code entity} for {@code viewer}, revealing the next layer if any. */
  boolean unset(GlowLayer layer, EntityRef entity, PlayerRef viewer);

  /** As {@link #unset(GlowLayer, EntityRef, PlayerRef)}, for an entity that may already be gone. */
  boolean unset(GlowLayer layer, UUID targetId, int runtimeEntityId, PlayerRef viewer);

  /** Removes {@code layer} from every entity for every viewer. */
  void clearLayer(GlowLayer layer);

  /** Forgets a viewer who left without sending anything to them. */
  void discardViewer(UUID viewerId);
}
