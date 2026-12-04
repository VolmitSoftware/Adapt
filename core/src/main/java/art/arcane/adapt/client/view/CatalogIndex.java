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
  private final Map<String, MasterworkGroupView> masterworkGroups = new LinkedHashMap<>();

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
      for (MasterworkGroupView group : skill.masterworkGroups()) {
        masterworkGroups.put(group.entry().id(), group);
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

  /** The adaptation, or the entry of the masterwork group, with that id; null when the catalog knows neither. */
  public AdaptationView adaptation(String id) {
    AdaptationView adaptation = adaptations.get(id);
    return adaptation != null ? adaptation : groupEntry(id);
  }

  /**
   * The adaptation as its own skill's pages show it: under its short name when the server sent one. A masterwork
   * group's entry is shown as it is.
   */
  public AdaptationView shown(String id) {
    AdaptationView adaptation = shown.get(id);
    return adaptation != null ? adaptation : groupEntry(id);
  }

  /**
   * The id of the page that opens for {@code id}: its masterwork group's entry for a member of a group the player learns
   * as one, else {@code id} itself.
   */
  public String page(PlayerView player, String id) {
    AdaptationView adaptation = adaptations.get(id);
    SkillView skill = adaptation == null ? null : skills.get(adaptation.skillId());
    MasterworkGroupView group = skill == null ? null : skill.masterworkGroupOf(id);
    return group != null && grouped(player, skill.id()) ? group.entry().id() : id;
  }

  /**
   * The members of the masterwork group {@code entry} stands for that have preferences, in the group's order and as
   * {@link #shown}; empty for an adaptation.
   */
  public List<AdaptationView> configurableMembers(AdaptationView entry) {
    MasterworkGroupView group = masterworkGroups.get(entry.id());
    List<AdaptationView> members = new ArrayList<>();
    if (group != null) {
      for (String id : group.members()) {
        AdaptationView member = shown.get(id);
        if (member != null && !member.preferences().isEmpty()) {
          members.add(member);
        }
      }
    }
    return members;
  }

  /** The adaptation ids whose recipes {@code entry}'s page shows: the members of the group it stands for, in order, else its own. */
  public List<String> recipePages(AdaptationView entry) {
    MasterworkGroupView group = masterworkGroups.get(entry.id());
    return group == null ? List.of(entry.id()) : group.members();
  }

  /** The masterwork group with that id, or null when {@code id} names none. */
  public MasterworkGroupView masterworkGroup(String id) {
    return masterworkGroups.get(id);
  }

  /**
   * Whether the player learns {@code skillId}'s masterwork groups as one: the skill has groups and the player's line
   * of it is masterworked.
   */
  public boolean grouped(PlayerView player, String skillId) {
    SkillView skill = skills.get(skillId);
    SkillLineView line = line(player, skillId);
    return skill != null && !skill.masterworkGroups().isEmpty() && line != null && line.masterwork().masterworked();
  }

  /**
   * The entries the player learns in {@code skill}: its adaptations, with the members of each masterwork group replaced
   * by the group's entry at the first member's place when the player is {@link #grouped}.
   */
  public List<AdaptationView> entries(PlayerView player, SkillView skill) {
    if (!grouped(player, skill.id())) {
      return skill.adaptations();
    }
    List<AdaptationView> entries = new ArrayList<>();
    for (AdaptationView adaptation : skill.adaptations()) {
      AdaptationView entry = entry(skill, adaptation);
      if (!entries.contains(entry)) {
        entries.add(entry);
      }
    }
    return entries;
  }

  /**
   * Whether the page of the entry's skill shows it: for a masterwork group's entry, whether the player learns the group
   * as one and the page shows any member.
   */
  public boolean shows(PlayerView player, AdaptationView entry) {
    PlayerAccess access = access(player);
    MasterworkGroupView group = masterworkGroups.get(entry.id());
    if (group == null) {
      return access.shows(entry.skillId(), entry.id());
    }
    if (!grouped(player, entry.skillId())) {
      return false;
    }
    for (String member : group.members()) {
      if (access.shows(entry.skillId(), member)) {
        return true;
      }
    }
    return false;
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
   * when the player may not open that page. For a {@link #grouped} player each masterwork group's entry stands in its
   * first shown member's place and the other members are left out. Adaptations the catalog does not know are left out,
   * and so are rows left empty by that.
   */
  public List<List<AdaptationView>> groups(PlayerView player, String skillId) {
    List<List<AdaptationView>> arranged = new ArrayList<>();
    SkillView skill = skills.get(skillId);
    boolean grouped = grouped(player, skillId);
    List<AdaptationView> placed = new ArrayList<>();
    for (List<String> row : access(player).rows(skillId)) {
      List<AdaptationView> views = new ArrayList<>();
      for (String id : row) {
        AdaptationView adaptation = shown.get(id);
        if (adaptation != null && grouped) {
          adaptation = entry(skill, adaptation);
        }
        if (adaptation != null && !placed.contains(adaptation)) {
          placed.add(adaptation);
          views.add(adaptation);
        }
      }
      if (!views.isEmpty()) {
        arranged.add(List.copyOf(views));
      }
    }
    return arranged;
  }

  private AdaptationView groupEntry(String id) {
    MasterworkGroupView group = masterworkGroups.get(id);
    return group == null ? null : group.entry();
  }

  private static AdaptationView entry(SkillView skill, AdaptationView adaptation) {
    MasterworkGroupView group = skill == null ? null : skill.masterworkGroupOf(adaptation.id());
    return group == null ? adaptation : group.entry();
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
   * The power a skill uses: one per held adaptation, and one per masterwork group the player learns as one however many
   * of its members are held.
   */
  public static int powerUsed(PlayerView player, SkillView skill) {
    Set<String> slots = new HashSet<>();
    for (AdaptationView adaptation : skill.adaptations()) {
      if (level(player, adaptation.id()) > 0) {
        MasterworkGroupView group = skill.masterworkGroupOf(adaptation.id());
        slots.add(group != null && level(player, group.entry().id()) > 0 ? group.entry().id() : adaptation.id());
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
