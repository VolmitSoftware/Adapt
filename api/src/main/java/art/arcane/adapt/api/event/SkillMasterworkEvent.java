package art.arcane.adapt.api.event;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/** A player is about to masterwork a skill. */
@ApiStatus.Experimental
public final class SkillMasterworkEvent extends ProgressEvent {
  private final Id skill;

  public SkillMasterworkEvent(PlayerRef player, Id skill) {
    super(player);
    this.skill = Objects.requireNonNull(skill, "skill");
  }

  /** The skill being masterworked. */
  public Id skill() {
    return skill;
  }
}
