package art.arcane.adapt.platform.event.entity;

import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.CancellableEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/** An evoker or illusioner starts casting a spell. Cancelling stops the cast before it charges. */
@ApiStatus.AvailableSince("1.0.0")
public final class EntitySpellCastEvent extends CancellableEvent {
  private final LivingRef caster;
  private final Id spell;

  public EntitySpellCastEvent(LivingRef caster, Id spell) {
    this.caster = Objects.requireNonNull(caster, "caster");
    this.spell = Objects.requireNonNull(spell, "spell");
  }

  /** The spellcaster. */
  public LivingRef caster() {
    return caster;
  }

  /** The spell: one of the ids on this class. */
  public Id spell() {
    return spell;
  }

  public static final Id SUMMON_VEX = new Id("minecraft", "summon_vex");
  public static final Id FANGS = new Id("minecraft", "fangs");
  public static final Id WOLOLO = new Id("minecraft", "wololo");
  public static final Id DISAPPEAR = new Id("minecraft", "disappear");
  public static final Id BLINDNESS = new Id("minecraft", "blindness");

  /** The spellcaster, same as {@link #caster()}. */
  public LivingRef entity() {
    return caster;
  }
}
