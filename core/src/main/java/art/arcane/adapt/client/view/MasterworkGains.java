package art.arcane.adapt.client.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntFunction;

/**
 * What masterworking one skill gives one player: the perk, the levels its adaptations act above their learned level,
 * the groups its adaptations level in (none for a skill that raises levels instead), then a row for every adaptation
 * the player learned and for every other one that declares a gain. Rows that gain something come first, then learned
 * ones that gain nothing, then unlearned ones, each in the skill's order. A row carries the level the adaptation acts
 * at before and after, the highest level it can act at once masterworked, and the stat lines the new level changes, each number
 * that moves as old » new.
 */
public record MasterworkGains(IconRef icon, String perk, int bonusLevels, List<Group> groups, List<Row> rows) {
  /** Nothing gained. */
  public static final MasterworkGains NONE = new MasterworkGains(IconRef.item("minecraft:nether_star"), "", 0, List.of(), List.of());
  /** The longest lead of a perk line that still reads as its name. */
  private static final int NAME_LIMIT = 32;

  public MasterworkGains {
    Objects.requireNonNull(icon, "icon");
    Objects.requireNonNull(perk, "perk");
    groups = List.copyOf(groups);
    rows = List.copyOf(rows);
  }

  /** The gains of {@code skill} under {@code rules} for a player with these adaptation {@code levels}. */
  public static MasterworkGains of(SkillView skill, MasterworkView rules, Map<String, Integer> levels) {
    MasterworkView.Entry entry = rules.entry(skill.id());
    List<Set> sets = new ArrayList<>(skill.masterworkGroups().size());
    for (MasterworkGroupView group : skill.masterworkGroups()) {
      sets.add(new Set(group.entry().name(), group.entry().icon(), group.perk(), group.members()));
    }
    List<Source> sources = new ArrayList<>(skill.adaptations().size());
    for (AdaptationView adaptation : skill.adaptations()) {
      if (!adaptation.enabled()) {
        continue;
      }
      MasterworkView.Gain gain = entry == null ? null : entry.gain(adaptation.id());
      int max = adaptation.maxLevel();
      sources.add(new Source(adaptation.id(), adaptation.name(), adaptation.icon(), levels.getOrDefault(adaptation.id(), 0), max,
          gain != null && gain.pastMax(), true, gain == null ? "" : gain.text(), (int level) -> {
            if (level <= 0) {
              return List.of();
            }
            if (level <= max) {
              return adaptation.statLines().get(level - 1);
            }
            int past = level - max - 1;
            return gain == null || past >= gain.pastMaxLines().size() ? List.of() : gain.pastMaxLines().get(past);
          }));
    }
    return of(skill.icon(), entry == null ? "" : entry.perk(), rules.bonusLevels(), sets, sources);
  }

  /**
   * The gains of a skill with this {@code icon} and {@code perk} whose adaptations are {@code sources}, in the skill's order. With
   * {@code sets} each member rises to the highest level among its set's members and nothing gets {@code bonus}; without
   * them every learned adaptation acts {@code bonus} levels higher, up to its max level unless it scales past it.
   */
  public static MasterworkGains of(IconRef icon, String perk, int bonus, List<Set> sets, List<Source> sources) {
    int levels = Math.max(0, bonus);
    List<Group> groups = new ArrayList<>(sets.size());
    for (Set set : sets) {
      List<String> members = new ArrayList<>(set.members().size());
      for (Source source : sources) {
        if (set.members().contains(source.id())) {
          members.add(source.name());
        }
      }
      groups.add(new Group(set.name(), set.icon(), set.perk(), members));
    }
    List<Row> gaining = new ArrayList<>();
    List<Row> still = new ArrayList<>();
    List<Row> unlearned = new ArrayList<>();
    for (Source source : sources) {
      int level = Math.max(0, source.level());
      int to = level;
      int cap = source.maxLevel();
      if (!sets.isEmpty()) {
        if (source.own()) {
          to = Math.max(level, Math.min(setLevel(sets, sources, source.id()), source.maxLevel()));
        }
      } else if (level > 0 && source.pastMax()) {
        to = level + levels;
        cap = source.maxLevel() + levels;
      } else if (level > 0) {
        to = Math.max(level, Math.min(source.maxLevel(), level + levels));
      }
      if (to <= 0 && source.text().isEmpty()) {
        continue;
      }
      Row row = new Row(source.id(), source.name(), source.icon(), level, to, cap, to > source.maxLevel(), source.text(),
          to > level ? StatChange.between(source.stats().apply(level), source.stats().apply(to)) : List.of());
      (to <= 0 ? unlearned : row.gains() ? gaining : still).add(row);
    }
    gaining.addAll(still);
    gaining.addAll(unlearned);
    return new MasterworkGains(icon, perk, sets.isEmpty() ? levels : 0, groups, gaining);
  }

  /** The highest level among the members of the set holding {@code id} that count for it; 0 outside every set. */
  private static int setLevel(List<Set> sets, List<Source> sources, String id) {
    int level = 0;
    for (Set set : sets) {
      if (!set.members().contains(id)) {
        continue;
      }
      for (Source source : sources) {
        if (source.own() && set.members().contains(source.id())) {
          level = Math.max(level, source.level());
        }
      }
    }
    return level;
  }

  /** Adaptations whose level rises. */
  public int raised() {
    int raised = 0;
    for (Row row : rows) {
      if (row.raised()) {
        raised++;
      }
    }
    return raised;
  }

  /** The perk's name: what leads its line up to the first colon; empty when the line has none near its start. */
  public String perkName() {
    int colon = colon();
    return colon < 0 ? "" : perk.substring(0, colon).trim();
  }

  /** What the perk does: its line after the name, opening on a capital as a sentence of its own. */
  public String perkText() {
    int colon = colon();
    return colon < 0 ? perk : sentence(perk.substring(colon + 1).trim());
  }

  /** {@code text} with its first letter in title case. */
  static String sentence(String text) {
    if (text.isEmpty()) {
      return text;
    }
    int first = text.codePointAt(0);
    int title = Character.toTitleCase(first);
    return title == first ? text : new StringBuilder(text.length()).appendCodePoint(title).append(text, Character.charCount(first), text.length()).toString();
  }

  private int colon() {
    for (int at = 0; at < Math.min(perk.length(), NAME_LIMIT); at++) {
      char letter = perk.charAt(at);
      if (letter == ':' || letter == '：') {
        return at;
      }
    }
    return -1;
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
   * One adaptation as the gains are worked out from: its icon, the level the player holds it at, its max level, whether its
   * bonus levels count past that, whether its level is the player's own and not lent by a region, its masterwork text
   * and its stat lines at a level.
   */
  public record Source(String id, String name, IconRef icon, int level, int maxLevel, boolean pastMax, boolean own, String text,
                       IntFunction<List<String>> stats) {
    public Source {
      Objects.requireNonNull(id, "id");
      Objects.requireNonNull(name, "name");
      Objects.requireNonNull(icon, "icon");
      Objects.requireNonNull(text, "text");
      Objects.requireNonNull(stats, "stats");
    }
  }

  /** One masterwork group as the gains are worked out from: its name, its icon, its perk and its members' ids. */
  public record Set(String name, IconRef icon, String perk, List<String> members) {
    public Set {
      Objects.requireNonNull(name, "name");
      Objects.requireNonNull(icon, "icon");
      Objects.requireNonNull(perk, "perk");
      members = List.copyOf(members);
    }
  }

  /** One masterwork group: its name, its icon, its perk (empty for none) and the names of the adaptations that level as one in it. */
  public record Group(String name, IconRef icon, String perk, List<String> members) {
    public Group {
      Objects.requireNonNull(name, "name");
      Objects.requireNonNull(icon, "icon");
      Objects.requireNonNull(perk, "perk");
      members = List.copyOf(members);
    }

    /** The members' names in one line. */
    public String listed() {
      return String.join(", ", members);
    }
  }

  /**
   * One adaptation: its icon, the level it acts at now and once masterworked (both 0 while unlearned), the highest level it can
   * act at once masterworked, whether the new level is past its max level, what else it gains (empty when only its
   * level changes) and the stat lines of the new level that differ from the old one's.
   */
  public record Row(String adaptationId, String name, IconRef icon, int from, int to, int cap, boolean pastMax, String text,
                    List<String> stats) {
    public Row {
      Objects.requireNonNull(adaptationId, "adaptationId");
      Objects.requireNonNull(name, "name");
      Objects.requireNonNull(icon, "icon");
      Objects.requireNonNull(text, "text");
      stats = List.copyOf(stats);
    }

    public boolean learned() {
      return from > 0;
    }

    public boolean raised() {
      return to > from;
    }

    /** Whether the masterwork changes anything about the adaptation. */
    public boolean gains() {
      return raised() || !text.isEmpty();
    }
  }
}
