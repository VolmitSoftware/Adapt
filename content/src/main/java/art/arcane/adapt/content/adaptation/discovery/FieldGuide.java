package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Insight, Field Notes and Keen Eye: a Field Notes kill of a species Insight is reading banks more
 * progress toward the same cap.
 */
public final class FieldGuide {
  public static final Id ID = Id.adapt("discovery/field_guide");
  public static final List<Id> MEMBERS = List.of(DiscoveryInsight.ID, DiscoveryFieldNotes.ID, DiscoveryKeenEye.ID);

  private FieldGuide() {
  }

  /** What a kill of {@code species} by {@code killer} banks: {@code increment}, times the Mastery's factor while Insight reads that species. */
  static double banked(DiscoveryFieldNotes notes, PlayerRef killer, Id species, double increment) {
    if (!notes.mastery(killer, ID)) {
      return increment;
    }
    for (Adaptation<?> adaptation : notes.getSkill().getAdaptations()) {
      if (adaptation instanceof DiscoveryInsight insight && insight.reading(killer.uuid(), species)) {
        return increment * Math.max(1D, notes.getConfig().fieldGuideProgressFactor);
      }
    }
    return increment;
  }
}
