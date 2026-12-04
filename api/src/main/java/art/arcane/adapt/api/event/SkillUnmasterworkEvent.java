package art.arcane.adapt.api.event;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/** A player's masterwork of a skill is about to be removed. */
@ApiStatus.Experimental
public final class SkillUnmasterworkEvent extends ProgressEvent {
  private final Id skill;

  public SkillUnmasterworkEvent(PlayerRef player, Id skill) {
    super(player);
    this.skill = Objects.requireNonNull(skill, "skill");
  }

  /** The skill whose masterwork is removed. */
  public Id skill() {
    return skill;
  }
}
