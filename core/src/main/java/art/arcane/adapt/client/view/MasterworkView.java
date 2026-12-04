package art.arcane.adapt.client.view;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * The catalog's Masterwork rules: the skill level masterworking needs, the levels a masterworked skill's adaptations
 * act above their learned level (never past their max), and the title and perk line of each skill that declares one.
 */
public record MasterworkView(int requiredLevel, int bonusLevels, List<Entry> skills) {
  public static final MasterworkView NONE = new MasterworkView(0, 0, List.of());

  public MasterworkView {
    if (requiredLevel < 0 || bonusLevels < 0) {
      throw new IllegalArgumentException("negative masterwork level");
    }
    skills = skills.stream().sorted(Comparator.comparing(Entry::skillId)).toList();
  }

  /** The title and perk of {@code skillId}, or null when the catalog lists none for it. */
  public Entry entry(String skillId) {
    for (Entry entry : skills) {
      if (entry.skillId().equals(skillId)) {
        return entry;
      }
    }
    return null;
  }

  /** The perk line of {@code skillId}; empty when it declares none. */
  public String perk(String skillId) {
    Entry entry = entry(skillId);
    return entry == null ? "" : entry.perk();
  }

  /**
   * The level a learned adaptation acts at once its skill is masterworked: {@code learned} raised by
   * {@link #bonusLevels}, never past {@code maxLevel}; an unlearned adaptation gains nothing.
   */
  public int boostedLevel(int learned, int maxLevel) {
    return learned <= 0 ? learned : Math.max(learned, Math.min(maxLevel, learned + bonusLevels));
  }

  /** One skill's masterwork title (plain text) and perk line. */
  public record Entry(String skillId, String title, String perk) {
    public Entry {
      Objects.requireNonNull(skillId, "skillId");
      Objects.requireNonNull(title, "title");
      Objects.requireNonNull(perk, "perk");
    }
  }
}
