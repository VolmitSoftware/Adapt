package art.arcane.adapt.api.declare;

import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

/**
 * The entity types Adapt registers. Each is generic; an {@link EntityStyle} in synced data decides how one instance
 * looks and behaves, so new content adds styles and never entity types.
 */
@ApiStatus.Experimental
public enum EntityKind {
  /** A positioned cue host that survives chunk reloads. */
  EFFECT_ANCHOR("effect_anchor"),
  /** A thrown item with spin, arc, pierce and return flight. */
  THROWN_ITEM("thrown_item"),
  /** A thrown block, or several moving as one rigid piece. */
  THROWN_BLOCK("thrown_block"),
  /** A styled projectile with a trail. */
  BOLT("bolt"),
  /** What a held creature or block rides while it is held. */
  HOLD_ANCHOR("hold_anchor"),
  /** A hook on a rope. */
  HOOK("hook"),
  /** A stand-in with a player's or mob's model. */
  DECOY("decoy"),
  /** An area with a dome or volume and enter and leave hooks. */
  FIELD("field");

  private final Id id;

  EntityKind(String path) {
    this.id = Id.adapt(path);
  }

  public Id id() {
    return id;
  }
}
