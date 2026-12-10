package art.arcane.adapt.client.view;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Lookups over one {@link CatalogView}, and what the chest menus would show a player as the server reported it in
 * {@link PlayerAccess}: which skills the skills list shows in which order, and a skill page's adaptation rows.
 * Adaptations carry their catalog name, which names their skill wherever that is not shown, except through
 * {@link #shown} and {@link #groups}, which serve their own skill's pages under the short names the server sent.
 */
public final class CatalogIndex {
  private final CatalogView catalog;
  private final Map<String, String> shortNames;
  private final Map<String, SkillView> skills = new LinkedHashMap<>();
  private final Map<String, AdaptationView> adaptations = new LinkedHashMap<>();
  private final Map<String, AdaptationView> shown = new LinkedHashMap<>();

  public CatalogIndex(CatalogView catalog, Map<String, String> shortNames) {
    this.catalog = Objects.requireNonNull(catalog, "catalog");
    this.shortNames = Objects.requireNonNull(shortNames, "shortNames");
    for (SkillView skill : catalog.skills()) {
      skills.put(skill.id(), skill);
      for (AdaptationView adaptation : skill.adaptations()) {
        adaptations.put(adaptation.id(), adaptation);
        String shortName = shortNames.get(adaptation.id());
        shown.put(adaptation.id(), shortName == null ? adaptation : adaptation.named(shortName));
      }
    }
  }

  public CatalogView catalog() {
    return catalog;
  }

  /** The short names this index was built with, by adaptation id. */
  public Map<String, String> shortNames() {
    return shortNames;
  }

  public SkillView skill(String id) {
    return skills.get(id);
  }

  /** The adaptation with that id; null when the catalog does not know it. */
  public AdaptationView adaptation(String id) {
    return adaptations.get(id);
  }

  /** The adaptation as its own skill's pages show it: under its short name when the server sent one. */
  public AdaptationView shown(String id) {
    return shown.get(id);
  }

  /** Whether the page of the adaptation's skill shows it to the player. */
  public boolean shows(PlayerView player, AdaptationView entry) {
    return access(player).shows(entry.skillId(), entry.id());
  }

  public List<AdaptationView> adaptations() {
    return List.copyOf(adaptations.values());
  }

  /** Display name of an adaptation, or its id when the catalog does not know it. */
  public String adaptationName(String id) {
    AdaptationView adaptation = adaptation(id);
    return adaptation == null ? id : adaptation.name();
  }

  /** The skills the chest skills menu lists for the player, in its order; skills the catalog does not know are left out. */
  public List<SkillView> visibleSkills(PlayerView player) {
    List<SkillView> shown = new ArrayList<>();
    for (String id : access(player).skills()) {
      SkillView skill = skills.get(id);
      if (skill != null) {
        shown.add(skill);
      }
    }
    return shown;
  }

  /**
   * The adaptation rows the chest page of {@code skillId} shows the player, in its order and as {@link #shown}; empty
   * when the player may not open that page. Adaptations the catalog does not know are left out, and so are rows left
   * empty by that.
   */
  public List<List<AdaptationView>> groups(PlayerView player, String skillId) {
    List<List<AdaptationView>> arranged = new ArrayList<>();
    for (List<String> row : access(player).rows(skillId)) {
      List<AdaptationView> views = new ArrayList<>();
      for (String id : row) {
        AdaptationView adaptation = shown.get(id);
        if (adaptation != null) {
          views.add(adaptation);
        }
      }
      if (!views.isEmpty()) {
        arranged.add(List.copyOf(views));
      }
    }
    return arranged;
  }

  /** What the player may see and do, or {@link PlayerAccess#NONE} before a player view arrived. */
  public static PlayerAccess access(PlayerView player) {
    return player == null ? PlayerAccess.NONE : player.access();
  }

  /** The player's line in {@code skillId}, or null. */
  public static SkillLineView line(PlayerView player, String skillId) {
    if (player == null) {
      return null;
    }
    for (SkillLineView line : player.skills()) {
      if (line.skillId().equals(skillId)) {
        return line;
      }
    }
    return null;
  }

  /** The paid level of an adaptation; 0 when not learned. */
  public static int level(PlayerView player, String adaptationId) {
    if (player == null) {
      return 0;
    }
    Integer level = player.adaptationLevels().get(adaptationId);
    return level == null ? 0 : Math.max(0, level);
  }

  /**
   * The level {@code adaptation} acts at for a player holding it at {@code level}: raised by the masterwork bonus of its
   * skill as the server raises it, past the max level only when its bonus counts there. Setting choices unlock at it and
   * masterwork bonus pips run up to it; costs, refunds and learned pips keep reading {@code level}.
   */
  public int effectLevel(PlayerView player, AdaptationView adaptation, int level) {
    SkillLineView line = line(player, adaptation.skillId());
    if (level <= 0 || line == null || !line.masterwork().masterworked()) {
      return level;
    }
    MasterworkView rules = catalog.masterwork();
    MasterworkView.Entry entry = rules.entry(adaptation.skillId());
    MasterworkView.Gain gain = entry == null ? null : entry.gain(adaptation.id());
    return gain != null && gain.pastMax() ? level + rules.bonusLevels() : rules.boostedLevel(level, adaptation.maxLevel());
  }

  /** Whether the player bought the Mastery {@code masteryId}. */
  public static boolean bought(PlayerView player, String masteryId) {
    return player != null && player.masteries().contains(masteryId);
  }

  /** Whether the player bought the capstone of {@code skillId}. */
  public static boolean capstone(PlayerView player, String skillId) {
    return player != null && player.capstones().contains(skillId);
  }

  /** The power a skill uses: one per held adaptation, and one per bought Mastery however many of its members are held. */
  public static int powerUsed(PlayerView player, SkillView skill) {
    Set<String> slots = new HashSet<>();
    for (AdaptationView adaptation : skill.adaptations()) {
      if (level(player, adaptation.id()) > 0) {
        MasteryView mastery = skill.masteryOf(adaptation.id());
        slots.add(mastery != null && bought(player, mastery.id()) ? mastery.id() : adaptation.id());
      }
    }
    return slots.size();
  }

  /** The value a preference resolves to for the player, or its default when the player view does not list it. */
  public static String preference(PlayerView player, PreferenceOwner owner, String ownerId, PreferenceView preference) {
    if (player != null) {
      PreferenceKey key = new PreferenceKey(owner, ownerId, preference.id());
      for (PreferenceValue value : player.preferences()) {
        if (value.key().equals(key)) {
          return value.value();
        }
      }
    }
    return preference.defaultValue();
  }
}
