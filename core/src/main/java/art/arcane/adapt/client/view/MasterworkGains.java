package art.arcane.adapt.client.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * What masterworking one skill gives one player, read from the catalog: the perk, the groups its adaptations level in
 * (none for a skill that raises levels instead), then a row for each adaptation that gains something, learned ones
 * first in the skill's order. A learned adaptation's row carries the level it acts at
 * before and after; an unlearned one's shows what it will gain once learned.
 */
public record MasterworkGains(String perk, List<Group> groups, List<Row> rows) {
  /** Nothing gained. */
  public static final MasterworkGains NONE = new MasterworkGains("", List.of(), List.of());

  public MasterworkGains {
    Objects.requireNonNull(perk, "perk");
    groups = List.copyOf(groups);
    rows = List.copyOf(rows);
  }

  /** The gains of {@code skill} under {@code rules} for a player with these adaptation {@code levels}. */
  public static MasterworkGains of(SkillView skill, MasterworkView rules, Map<String, Integer> levels) {
    MasterworkView.Entry entry = rules.entry(skill.id());
    List<Group> groups = new ArrayList<>(skill.masterworkGroups().size());
    for (MasterworkGroupView group : skill.masterworkGroups()) {
      List<String> members = new ArrayList<>(group.members().size());
      for (AdaptationView adaptation : skill.adaptations()) {
        if (group.members().contains(adaptation.id())) {
          members.add(adaptation.name());
        }
      }
      groups.add(new Group(group.entry().name(), members));
    }
    boolean raises = groups.isEmpty();
    List<Row> learned = new ArrayList<>();
    List<Row> unlearned = new ArrayList<>();
    for (AdaptationView adaptation : skill.adaptations()) {
      int level = Math.max(0, levels.getOrDefault(adaptation.id(), 0));
      MasterworkView.Gain gain = entry == null ? null : entry.gain(adaptation.id());
      int boosted = level;
      if (raises && level > 0) {
        boosted = gain != null && gain.pastMax() ? level + rules.bonusLevels() : rules.boostedLevel(level, adaptation.maxLevel());
      }
      String text = gain == null ? "" : gain.text();
      if (text.isEmpty() && boosted == level) {
        continue;
      }
      (level > 0 ? learned : unlearned).add(new Row(adaptation.id(), adaptation.name(), level, boosted,
          boosted > adaptation.maxLevel(), text));
    }
    learned.addAll(unlearned);
    return new MasterworkGains(entry == null ? "" : entry.perk(), groups, learned);
  }

  /** Learned adaptations whose level rises. */
  public int raised() {
    int raised = 0;
    for (Row row : rows) {
      if (row.to() > row.from()) {
        raised++;
      }
    }
    return raised;
  }

  /** One masterwork group: its name and the names of the adaptations that level as one in it. */
  public record Group(String name, List<String> members) {
    public Group {
      Objects.requireNonNull(name, "name");
      members = List.copyOf(members);
    }

    /** The members' names in one line. */
    public String listed() {
      return String.join(", ", members);
    }
  }

  /** The groups' names in one line. */
  public String groupNames() {
    List<String> names = new ArrayList<>(groups.size());
    for (Group group : groups) {
      names.add(group.name());
    }
    return String.join(", ", names);
  }

  /**
   * One adaptation: the level it acts at now and once masterworked (both 0 while unlearned), whether that is past its
   * max level, and what else it gains, empty when only its level changes.
   */
  public record Row(String adaptationId, String name, int from, int to, boolean pastMax, String text) {
    public Row {
      Objects.requireNonNull(adaptationId, "adaptationId");
      Objects.requireNonNull(name, "name");
      Objects.requireNonNull(text, "text");
    }

    public boolean learned() {
      return from > 0;
    }

    public boolean raised() {
      return to > from;
    }
  }
}
