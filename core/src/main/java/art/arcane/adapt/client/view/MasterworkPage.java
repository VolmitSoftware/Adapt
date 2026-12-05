package art.arcane.adapt.client.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A skill's masterwork page as every menu lists it: sections of entries, built from {@link MasterworkGains} alone. A
 * menu draws each section's heading and its entries the same way whatever the section holds, so a new kind of section
 * needs a heading and nothing else. The perk comes first, then what the skill's adaptations gain (their levels, or
 * the groups they level in), then what unlearned adaptations gain once learned, then what it costs and what the masterwork closes off.
 */
public final class MasterworkPage {
  /** The entry that says the masterwork rules out mutating the skill. */
  public static final String NO_MUTATION = "no_mutation";
  /** The entry that says the masterwork cannot be undone. */
  public static final String PERMANENT = "permanent";
  /** The entry that gives the skill level masterworking needs. */
  public static final String COST_LEVEL = "cost_level";
  /** The entry that gives the knowledge masterworking spends. */
  public static final String COST_KNOWLEDGE = "cost_knowledge";
  private static final IconRef COST_LEVEL_ICON = IconRef.item("minecraft:experience_bottle");
  private static final IconRef COST_KNOWLEDGE_ICON = IconRef.item("minecraft:book");
  private static final IconRef NO_MUTATION_ICON = IconRef.item("minecraft:barrier");
  private static final IconRef PERMANENT_ICON = IconRef.item("minecraft:bedrock");
  private static final String ARROW = " » ";

  private MasterworkPage() {
  }

  /** What a section holds. */
  public enum Kind {
    PERK,
    LEVELS,
    GROUPS,
    WHEN_LEARNED,
    COST,
    CLOSES
  }

  /** How an entry reads: something gained, something unchanged, or something given up. */
  public enum Tone {
    GAIN,
    STILL,
    CLOSED
  }

  /** The words a menu supplies in the viewer's language. */
  public interface Words {
    /** The heading of a section of {@code kind} for these {@code gains}. */
    String heading(Kind kind, MasterworkGains gains);

    /** The name of the {@link Kind#CLOSES} entry {@code id}: {@link #NO_MUTATION} or {@link #PERMANENT}. */
    String closes(String id);

    /** The label of the {@link Kind#COST} entry {@code id}: {@link #COST_LEVEL} or {@link #COST_KNOWLEDGE}. */
    String cost(String id);

    /** What a learned adaptation that gains nothing shows for its value. */
    String noChange();

    /** The highest level an adaptation can act at, {@code level} being a numeral. */
    String cap(String level);

    /** The mark of a level past the adaptation's max. */
    String pastMax();

    /** {@code level} as a numeral. */
    String numeral(int level);
  }

  /** One section: its kind, its heading and its entries. */
  public record Section(Kind kind, String heading, List<Entry> entries) {
    public Section {
      Objects.requireNonNull(kind, "kind");
      Objects.requireNonNull(heading, "heading");
      entries = List.copyOf(entries);
    }
  }

  /**
   * One entry: its icon and name, a short value beside the name (empty for none), the lines under it, how it reads and
   * the level its icon carries (0 for none).
   */
  public record Entry(String id, IconRef icon, String name, String value, List<String> lines, Tone tone, int level) {
    public Entry {
      Objects.requireNonNull(id, "id");
      Objects.requireNonNull(icon, "icon");
      Objects.requireNonNull(name, "name");
      Objects.requireNonNull(value, "value");
      Objects.requireNonNull(tone, "tone");
      lines = List.copyOf(lines);
    }

    /** The entry as the mutation menus' medallions and cells take one: its value and lines as the detail. */
    public MutationEntry token() {
      List<String> detail = new ArrayList<>(lines.size() + 1);
      if (!value.isEmpty()) {
        detail.add(value);
      }
      detail.addAll(lines);
      return new MutationEntry(id, icon, name, String.join("\n", detail), level);
    }
  }

  /**
   * The sections of {@code gains} in {@code words}; a section without entries is left out. With {@code owned} the
   * skill is masterworked: a raised adaptation shows the level it acts at, then the level it holds and what was added.
   * The cost is the skill level masterworking needs, {@code requiredLevel}, and the knowledge it spends, which is none.
   */
  public static List<Section> of(MasterworkGains gains, Words words, boolean owned, int requiredLevel) {
    List<Section> sections = new ArrayList<>(Kind.values().length);
    if (!gains.perk().isEmpty()) {
      String name = gains.perkName();
      sections.add(section(Kind.PERK, gains, words, List.of(new Entry("perk", gains.icon(),
          name.isEmpty() ? gains.perk() : name, "", name.isEmpty() ? List.of() : List.of(gains.perkText()), Tone.GAIN, 0))));
    }
    List<Entry> groups = new ArrayList<>(gains.groups().size());
    for (int index = 0; index < gains.groups().size(); index++) {
      MasterworkGains.Group group = gains.groups().get(index);
      List<String> lines = new ArrayList<>(2);
      if (!group.perk().isEmpty()) {
        lines.add(group.perk());
      }
      lines.add(group.listed());
      groups.add(new Entry("group:" + index, group.icon(), group.name(), "", lines, Tone.GAIN, 0));
    }
    sections.add(section(Kind.GROUPS, gains, words, groups));
    List<Entry> levels = new ArrayList<>();
    List<Entry> unlearned = new ArrayList<>();
    for (MasterworkGains.Row row : gains.rows()) {
      (row.to() > 0 ? levels : unlearned).add(entry(row, words, owned));
    }
    sections.add(section(Kind.LEVELS, gains, words, levels));
    sections.add(section(Kind.WHEN_LEARNED, gains, words, unlearned));
    sections.add(section(Kind.COST, gains, words, List.of(
        new Entry(COST_LEVEL, COST_LEVEL_ICON, words.cost(COST_LEVEL), Integer.toString(Math.max(0, requiredLevel)), List.of(),
            Tone.STILL, 0),
        new Entry(COST_KNOWLEDGE, COST_KNOWLEDGE_ICON, words.cost(COST_KNOWLEDGE), "0", List.of(), Tone.STILL, 0))));
    sections.add(section(Kind.CLOSES, gains, words, List.of(
        new Entry(NO_MUTATION, NO_MUTATION_ICON, words.closes(NO_MUTATION), "", List.of(), Tone.CLOSED, 0),
        new Entry(PERMANENT, PERMANENT_ICON, words.closes(PERMANENT), "", List.of(), Tone.CLOSED, 0))));
    sections.removeIf((Section section) -> section.entries().isEmpty());
    return sections;
  }

  private static Section section(Kind kind, MasterworkGains gains, Words words, List<Entry> entries) {
    return new Section(kind, entries.isEmpty() ? "" : words.heading(kind, gains), entries);
  }

  /**
   * One adaptation: as its value the level before and after, or once {@code owned} the level in force with the level
   * held and the levels added, then its cap; under it its changed stats and its own gain.
   */
  private static Entry entry(MasterworkGains.Row row, Words words, boolean owned) {
    String value = "";
    if (row.raised()) {
      String levels = owned
          ? words.numeral(row.to()) + "  (" + words.numeral(row.from()) + " +" + (row.to() - row.from()) + ")"
          : words.numeral(row.from()) + ARROW + words.numeral(row.to());
      value = levels + "  " + (row.pastMax() ? words.pastMax() : words.cap(words.numeral(row.cap())));
    } else if (row.to() > 0 && !row.gains()) {
      value = words.noChange();
    }
    List<String> lines = new ArrayList<>(row.stats().size() + 1);
    lines.addAll(row.stats());
    if (!row.text().isEmpty()) {
      lines.add(row.text());
    }
    return new Entry(row.adaptationId(), row.icon(), row.name(), value, lines, row.gains() ? Tone.GAIN : Tone.STILL, row.to());
  }
}
