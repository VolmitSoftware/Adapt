package art.arcane.adapt.client.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.IntFunction;

/**
 * What masterworking one skill gives one player: the perk, the levels its adaptations act above their learned level,
 * the Masteries and capstone it offers and where each stands for the player, then a row for every adaptation the
 * player learned and for every other one that declares a gain. Rows that gain something come first, then learned ones
 * that gain nothing, then unlearned ones, each in the skill's order. A row carries the level the adaptation acts at
 * before and after, the highest level it can act at once masterworked, and the stat lines the new level changes, each
 * number that moves as old » new.
 */
public record MasterworkGains(IconRef icon, String perk, int bonusLevels, List<Mastery> masteries, Capstone capstone,
                              List<Row> rows) {
  /** Nothing gained. */
  public static final MasterworkGains NONE = new MasterworkGains(IconRef.item("minecraft:nether_star"), "", 0, List.of(), null, List.of());
  /** The longest lead of a perk line that still reads as its name. */
  private static final int NAME_LIMIT = 32;

  public MasterworkGains {
    Objects.requireNonNull(icon, "icon");
    Objects.requireNonNull(perk, "perk");
    masteries = List.copyOf(masteries);
    rows = List.copyOf(rows);
  }

  /** The gains of {@code skill} under {@code rules} for {@code player}. */
  public static MasterworkGains of(SkillView skill, MasterworkView rules, PlayerView player) {
    MasterworkView.Entry entry = rules.entry(skill.id());
    SkillLineView line = CatalogIndex.line(player, skill.id());
    boolean masterworked = line != null && line.masterwork().masterworked();
    boolean free = CatalogIndex.access(player).debug();
    long knowledge = line == null ? 0L : line.knowledge();
    boolean complete = true;
    List<Set> sets = new ArrayList<>(skill.masteries().size());
    for (MasteryView mastery : skill.masteries()) {
      boolean bought = CatalogIndex.bought(player, mastery.id());
      complete &= bought;
      sets.add(new Set(mastery.id(), mastery.name(), mastery.icon(), mastery.perk(), mastery.members(),
          State.of(bought, masterworked, true, free || knowledge >= rules.masteryCost()), rules.masteryCost()));
    }
    Capstone capstone = entry == null || entry.capstone().isEmpty() ? null : new Capstone(entry.capstone(),
        State.of(CatalogIndex.capstone(player, skill.id()), masterworked, complete, free || knowledge >= rules.capstoneCost()),
        rules.capstoneCost());
    List<Source> sources = new ArrayList<>(skill.adaptations().size());
    for (AdaptationView adaptation : skill.adaptations()) {
      if (!adaptation.enabled()) {
        continue;
      }
      MasterworkView.Gain gain = entry == null ? null : entry.gain(adaptation.id());
      int max = adaptation.maxLevel();
      sources.add(new Source(adaptation.id(), adaptation.name(), adaptation.icon(), CatalogIndex.level(player, adaptation.id()), max,
          gain != null && gain.pastMax(), gain == null ? "" : gain.text(), (int level) -> {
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
    return of(skill.icon(), entry == null ? "" : entry.perk(), rules.bonusLevels(), sets, capstone, sources);
  }

  /**
   * The gains of a skill with this {@code icon} and {@code perk} whose adaptations are {@code sources}, in the skill's
   * order: every learned adaptation acts {@code bonus} levels higher, up to its max level unless it scales past it.
   * {@code sets} are its Masteries and {@code capstone} its capstone, or null for none.
   */
  public static MasterworkGains of(IconRef icon, String perk, int bonus, List<Set> sets, Capstone capstone, List<Source> sources) {
    int levels = Math.max(0, bonus);
    List<Mastery> masteries = new ArrayList<>(sets.size());
    for (Set set : sets) {
      List<Member> members = new ArrayList<>(set.members().size());
      for (Source source : sources) {
        if (set.members().contains(source.id())) {
          members.add(new Member(source.id(), source.name(), source.icon(), Math.max(0, source.level())));
        }
      }
      masteries.add(new Mastery(set.id(), set.name(), set.icon(), set.perk(), members, set.state(), set.cost()));
    }
    List<Row> gaining = new ArrayList<>();
    List<Row> still = new ArrayList<>();
    List<Row> unlearned = new ArrayList<>();
    for (Source source : sources) {
      int level = Math.max(0, source.level());
      int to = level;
      int cap = source.maxLevel();
      if (level > 0 && source.pastMax()) {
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
    return new MasterworkGains(icon, perk, levels, masteries, capstone, gaining);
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
    return nameOf(perk);
  }

  /** What the perk does: its line after the name, opening on a capital as a sentence of its own. */
  public String perkText() {
    return textOf(perk);
  }

  /** The name leading {@code line} up to its first colon; empty when the line has none near its start. */
  static String nameOf(String line) {
    int colon = colon(line);
    return colon < 0 ? "" : line.substring(0, colon).trim();
  }

  /** {@code line} after its name, opening on a capital as a sentence of its own; the whole line when it has no name. */
  static String textOf(String line) {
    int colon = colon(line);
    return colon < 0 ? line : sentence(line.substring(colon + 1).trim());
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

  private static int colon(String line) {
    for (int at = 0; at < Math.min(line.length(), NAME_LIMIT); at++) {
      char letter = line.charAt(at);
      if (letter == ':' || letter == '：') {
        return at;
      }
    }
    return -1;
  }

  /**
   * One adaptation as the gains are worked out from: its icon, the level the player holds it at, its max level, whether its
   * bonus levels count past that, its masterwork text and its stat lines at a level.
   */
  public record Source(String id, String name, IconRef icon, int level, int maxLevel, boolean pastMax, String text,
                       IntFunction<List<String>> stats) {
    public Source {
      Objects.requireNonNull(id, "id");
      Objects.requireNonNull(name, "name");
      Objects.requireNonNull(icon, "icon");
      Objects.requireNonNull(text, "text");
      Objects.requireNonNull(stats, "stats");
    }
  }

  /** Where a Mastery or capstone stands for a player. */
  public enum State {
    /** Bought. */
    BOUGHT,
    /** For sale, and the player can pay. */
    AVAILABLE,
    /** For sale, but the player lacks the knowledge. */
    KNOWLEDGE,
    /** A capstone whose skill has a Mastery the player has not bought. */
    MASTERIES,
    /** The skill is not masterworked. */
    LOCKED;

    /** The state of something {@code bought} or not, of a skill {@code masterworked} or not. */
    public static State of(boolean bought, boolean masterworked, boolean complete, boolean affordable) {
      if (bought) {
        return BOUGHT;
      }
      if (!masterworked) {
        return LOCKED;
      }
      if (!complete) {
        return MASTERIES;
      }
      return affordable ? AVAILABLE : KNOWLEDGE;
    }
  }

  /** One Mastery as the gains are worked out from: its name, icon, joint effect, its members' ids, its state and its cost. */
  public record Set(String id, String name, IconRef icon, String perk, List<String> members, State state, int cost) {
    public Set {
      Objects.requireNonNull(id, "id");
      Objects.requireNonNull(name, "name");
      Objects.requireNonNull(icon, "icon");
      Objects.requireNonNull(perk, "perk");
      Objects.requireNonNull(state, "state");
      members = List.copyOf(members);
    }
  }

  /** One Mastery: its name, icon, joint effect (empty for none), the adaptations it binds, its state and its cost in knowledge. */
  public record Mastery(String id, String name, IconRef icon, String perk, List<Member> members, State state, int cost) {
    public Mastery {
      Objects.requireNonNull(id, "id");
      Objects.requireNonNull(name, "name");
      Objects.requireNonNull(icon, "icon");
      Objects.requireNonNull(perk, "perk");
      Objects.requireNonNull(state, "state");
      members = List.copyOf(members);
    }
  }

  /** One adaptation a Mastery binds, and the level the player holds it at. */
  public record Member(String id, String name, IconRef icon, int level) {
    public Member {
      Objects.requireNonNull(id, "id");
      Objects.requireNonNull(name, "name");
      Objects.requireNonNull(icon, "icon");
    }
  }

  /** A skill's capstone: what it adds to the perk, led by its own name when it has one, its state and its cost in knowledge. */
  public record Capstone(String text, State state, int cost) {
    public Capstone {
      Objects.requireNonNull(text, "text");
      Objects.requireNonNull(state, "state");
    }

    /** The capstone's own name: what leads its text up to the first colon; empty when it goes by the perk's. */
    public String name() {
      return nameOf(text);
    }

    /** What the capstone adds: its text after its name. */
    public String effect() {
      return textOf(text);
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
