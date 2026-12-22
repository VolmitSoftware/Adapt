package art.arcane.adapt.platform.event.entity;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.CancellableEvent;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * An entity is about to be knocked back or pushed. Cancelling stops the knockback. Mutable: knockback vector,
 * cancelled.
 *
 * <p>Knockback with a known pushing entity posts {@link EntityPushedByEntityAttackEvent}, which handlers of this class
 * receive too.
 */
@ApiStatus.AvailableSince("1.0.0")
public class EntityKnockbackEvent extends CancellableEvent {
  private final EntityRef entity;
  private final Cause cause;
  private Vec3 knockback;
  private EntityRef source;
  private EntityRef attacker;

  public EntityKnockbackEvent(EntityRef entity, Cause cause, Vec3 knockback) {
    this.entity = Objects.requireNonNull(entity, "entity");
    this.cause = cause == null ? Cause.UNKNOWN : cause;
    this.knockback = Objects.requireNonNull(knockback, "knockback");
  }

  /** The entity being knocked back. */
  public EntityRef entity() {
    return entity;
  }

  /** What caused the knockback; {@link Cause#UNKNOWN} when the platform cannot tell. */
  public Cause cause() {
    return cause;
  }

  /** The velocity the knockback adds, in blocks per tick. */
  public Vec3 knockback() {
    return knockback;
  }

  /**
   * The entity the knockback comes from: the projectile, the wind charge, the exploding creeper or TNT, the attacker
   * for a plain hit. Null when the platform cannot tell.
   */
  public @Nullable EntityRef source() {
    return source != null ? source : attacker();
  }

  /**
   * The entity responsible: the shooter of a projectile or wind charge, the igniter of TNT, the attacker of a hit.
   * Null when the platform cannot tell.
   */
  public @Nullable EntityRef attacker() {
    if (attacker != null) {
      return attacker;
    }
    return this instanceof EntityPushedByEntityAttackEvent pushed ? pushed.pushedBy() : null;
  }

  /** Set by the platform bridge. Handlers do not call it. */
  @ApiStatus.Internal
  public void setSources(@Nullable EntityRef source, @Nullable EntityRef attacker) {
    this.source = source;
    this.attacker = attacker;
  }

  /** Replaces the knockback velocity. */
  public void setKnockback(Vec3 knockback) {
    this.knockback = Objects.requireNonNull(knockback, "knockback");
  }

  /**
   * Knockback causes with Paper's names.
   * A {@code switch} over this enum needs a default branch: minor releases add constants.
   */
  public enum Cause {
    /** Knockback from damage with no direct entity. */
    DAMAGE,
    /** Knockback from a hit by an entity. */
    ENTITY_ATTACK,
    EXPLOSION,
    SHIELD_BLOCK,
    SWEEP_ATTACK,
    PUSH,
    /** The platform could not tell the cause. */
    UNKNOWN
  }
}
