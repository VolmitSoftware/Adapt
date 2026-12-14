package art.arcane.adapt.api.viewer;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.internal.Presentation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.List;
import java.util.UUID;

/**
 * Outlines, lines and ghost blocks one player's client draws, grouped by channel and key like
 * {@link ViewerDisplayPort}. A show with a key in use replaces it; {@code durationTicks} 0 means until cleared. Each
 * show reports false for a viewer whose client does not draw marks, and the caller then uses
 * {@link ViewerDisplayPort} as before.
 */
@ApiStatus.Experimental
public interface MarkPort {
  enum Pointer {
    SCREEN_EDGE, COMPASS_STRIP
  }

  MarkPort NONE = new MarkPort() {
  };

  static MarkPort current() {
    return Presentation.port(MarkPort.class, Engine.port(MarkPort.class, NONE));
  }

  /** Whether this viewer's client draws marks. */
  default boolean renders(PlayerRef viewer) {
    return false;
  }

  default boolean box(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size, MarkStyle style,
                      int durationTicks) {
    return false;
  }

  default boolean line(String channel, String key, PlayerRef viewer, Loc start, Loc end, MarkStyle style,
                       int durationTicks) {
    return false;
  }

  /**
   * A work area from {@code minimum} spanning {@code size}: its faces seen from inside and out, its edges, corners and
   * footprint on the ground, in the style's colour. Opacity at or above 1 draws it as the area being edited.
   */
  default boolean area(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size, MarkStyle style,
                       int durationTicks) {
    return false;
  }

  /** A translucent copy of {@code block} at the block of {@code location}. */
  default boolean ghost(String channel, String key, PlayerRef viewer, Loc location, BlockStateRef block,
                        MarkStyle style, int durationTicks) {
    return false;
  }

  /** A solid copy of {@code block} scaled into the box from {@code minimum} spanning {@code size}, with no outline. */
  default boolean solid(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size, BlockStateRef block,
                        int durationTicks) {
    return false;
  }

  /** An outline that follows {@code entity}. */
  default boolean entity(String channel, String key, PlayerRef viewer, EntityRef entity, MarkStyle style,
                         int durationTicks) {
    return false;
  }

  /** A floating line of text at {@code location}, drawn in the style's colour. */
  default boolean text(String channel, String key, PlayerRef viewer, Loc location, String text, MarkStyle style,
                       int durationTicks) {
    return false;
  }

  /** Lines of text that float beside {@code entity} and follow it. */
  default boolean entityText(String channel, String key, PlayerRef viewer, EntityRef entity, List<String> lines,
                             MarkStyle style, int durationTicks) {
    return false;
  }

  /** A health bar over {@code entity} with a notch at {@code notch}, a share of maximum health from 0 to 1. */
  default boolean healthBar(String channel, String key, PlayerRef viewer, EntityRef entity, double notch,
                            MarkStyle style, int durationTicks) {
    return false;
  }

  /** A HUD marker pointing at {@code target}: at the screen edge, or on a compass strip at the top of the screen. */
  default boolean pointer(String channel, String key, PlayerRef viewer, Loc target, Pointer kind, MarkStyle style,
                          int durationTicks) {
    return false;
  }

  /**
   * Draws the block-breaking crack at {@code stage} 0 to 9 on the block at {@code block} for {@code viewer}, as a decal
   * on its faces, for {@code ticks}.
   */
  default boolean crack(String channel, String key, PlayerRef viewer, Loc block, int stage, int ticks) {
    return false;
  }

  default void clearViewer(String channel, UUID viewerId) {
  }

  default void clearViewerKey(String channel, String key, UUID viewerId) {
  }

  default void clearChannel(String channel) {
  }
}
