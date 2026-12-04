package art.arcane.adapt.client.view;

import java.util.Objects;

/**
 * A player's progress in one skill. {@code progress} is 0..1 toward the next level; {@code xpToNext} is what remains;
 * {@code masterwork} is where the skill stands on Masterwork.
 */
public record SkillLineView(String skillId, double xp, int level, double progress, double xpToNext, long knowledge,
                            MasterworkState masterwork) {
  public SkillLineView {
    Objects.requireNonNull(skillId, "skillId");
    Objects.requireNonNull(masterwork, "masterwork");
  }
}
