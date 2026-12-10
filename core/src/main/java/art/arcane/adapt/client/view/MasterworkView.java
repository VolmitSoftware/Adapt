package art.arcane.adapt.client.view;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * The catalog's Masterwork rules: the skill level masterworking needs, the levels a masterworked skill's adaptations
 * act above their learned level (never past their max), the knowledge a Mastery and a capstone cost, and the title,
 * perk line and capstone line of each skill that declares one.
 */
public record MasterworkView(int requiredLevel, int bonusLevels, int masteryCost, int capstoneCost, List<Entry> skills) {
  public static final MasterworkView NONE = new MasterworkView(0, 0, 0, 0, List.of());

  public MasterworkView {
    if (requiredLevel < 0 || bonusLevels < 0 || masteryCost < 0 || capstoneCost < 0) {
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

  /**
   * One skill's masterwork title (plain text), perk line, what masterworking adds to each of its adaptations that
   * declares something, in the skill's adaptation order, and what its capstone adds to the perk (empty for none).
   */
  public record Entry(String skillId, String title, String perk, List<Gain> gains, String capstone) {
    public Entry {
      Objects.requireNonNull(skillId, "skillId");
      Objects.requireNonNull(title, "title");
      Objects.requireNonNull(perk, "perk");
      Objects.requireNonNull(capstone, "capstone");
      gains = List.copyOf(gains);
    }

    /** An entry without a capstone. */
    public Entry(String skillId, String title, String perk, List<Gain> gains) {
      this(skillId, title, perk, gains, "");
    }

    /** An entry that names no adaptation gains. */
    public Entry(String skillId, String title, String perk) {
      this(skillId, title, perk, List.of(), "");
    }

    /** What masterworking adds to {@code adaptationId}; null when it declares nothing. */
    public Gain gain(String adaptationId) {
      for (Gain gain : gains) {
        if (gain.adaptationId().equals(adaptationId)) {
          return gain;
        }
      }
      return null;
    }
  }

  /**
   * What masterworking the skill adds to one adaptation: {@code text} in plain text, empty when it declares none,
   * whether its bonus levels count past its max level, and for one that does its stat lines at each level past the max,
   * index 0 being the first.
   */
  public record Gain(String adaptationId, String text, boolean pastMax, List<List<String>> pastMaxLines) {
    public Gain {
      Objects.requireNonNull(adaptationId, "adaptationId");
      Objects.requireNonNull(text, "text");
      pastMaxLines = AdaptationView.copyLines(pastMaxLines);
    }

    /** A gain without stat lines past the max level. */
    public Gain(String adaptationId, String text, boolean pastMax) {
      this(adaptationId, text, pastMax, List.of());
    }
  }
}
