package art.arcane.adapt.api.player;

import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.Optional;

/** The outcome of a masterwork or unmasterwork. Adapt creates results; new accessors may be added. */
@ApiStatus.Experimental
@ApiStatus.NonExtendable
public interface MasterworkResult {
  /** How the call ended. */
  Status status();

  /** The skill, set when the status is a success. */
  Optional<Id> skill();

  /** Whether the status is {@link Status#MASTERWORKED} or {@link Status#UNMASTERWORKED}. */
  default boolean succeeded() {
    return status() == Status.MASTERWORKED || status() == Status.UNMASTERWORKED;
  }

  /**
   * How a masterwork or unmasterwork ended.
   * A {@code switch} over this enum needs a default branch: minor releases add constants.
   */
  enum Status {
    /** The skill was masterworked. */
    MASTERWORKED,
    /** The masterwork was removed. */
    UNMASTERWORKED,
    /** The skill id names no registered skill. */
    UNKNOWN_SKILL,
    /** The skill is disabled or vetoed. */
    UNAVAILABLE_SKILL,
    /** The skill is part of a mutation or is a mutated skill. */
    MUTATED,
    /** The skill is already masterworked. */
    ALREADY_MASTERWORKED,
    /** Unmasterwork was asked for a skill that is not masterworked. */
    NOT_MASTERWORKED,
    /** The skill is below the level the server requires, the mutation level. */
    LEVEL_TOO_LOW,
    /** A listener cancelled the event. */
    CANCELLED
  }
}
