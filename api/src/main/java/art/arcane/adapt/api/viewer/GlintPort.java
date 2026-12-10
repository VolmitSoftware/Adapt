package art.arcane.adapt.api.viewer;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.internal.Presentation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import org.jetbrains.annotations.ApiStatus;

/**
 * The enchantment glint on an item an entity wears or holds, drawn on clients. Where {@link #available()} is false the
 * calls report false.
 */
@ApiStatus.Experimental
public interface GlintPort {
  GlintPort NONE = new GlintPort() {
  };

  static GlintPort current() {
    return Presentation.port(GlintPort.class, Engine.port(GlintPort.class, NONE));
  }

  default boolean available() {
    return false;
  }

  /**
   * Draws the glint on {@code slot} at strength {@code from}, moving to {@code to} over {@code ticks}; 0 is no glint
   * and 1 full. It ends at {@code to} and stays until cleared or the item leaves the slot.
   */
  default boolean glint(EntityRef holder, EquipmentSlot slot, float from, float to, int ticks) {
    return false;
  }

  /** Back to the item's own glint. */
  default void clear(EntityRef holder, EquipmentSlot slot) {
  }
}
