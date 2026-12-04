package art.arcane.adapt.client.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * What the server will accept for a learn or unlearn, worked out from the catalog and the player view so the screens
 * can explain a refusal before the player asks. The checks run in the server's order (requirements, power,
 * knowledge) and follow the player's {@link PlayerAccess}: debug mode skips power, knowledge, permanence and
 * dependents and pays no refund, and no-refund servers pay none either. The server still decides, and economy costs
 * are only known there.
 */
public final class LearnRules {
  private LearnRules() {
  }

  /** Knowledge to go from {@code from} to {@code to}: the sum of the per-level costs in between. */
  public static int knowledgeCost(AdaptationView adaptation, int from, int to) {
    return sum(adaptation.knowledgeCosts(), from, to);
  }

  /** Power the move from {@code from} to {@code to} takes: 1 to start holding the adaptation, nothing for further levels. */
  public static int powerCost(AdaptationView adaptation, int from, int to) {
    return sum(adaptation.powerCosts(), from, to);
  }

  /** Knowledge given back when going down from {@code from} to {@code to}. */
  public static int refund(AdaptationView adaptation, int to, int from) {
    return sum(adaptation.refunds(), to, from);
  }

  /**
   * Knowledge the server gives the player back when {@code adaptation} goes down from its level {@code from} to
   * {@code to}: for a masterwork group's entry what its members were paid for, as the player view reports it.
   */
  public static int refund(PlayerView player, AdaptationView adaptation, int to, int from) {
    List<Integer> paid = player == null ? null : player.groupRefunds().get(adaptation.id());
    if (paid == null) {
      return refund(adaptation, to, from);
    }
    return to >= 0 && to < from && to < paid.size() ? paid.get(to) : 0;
  }

  public static long knowledge(PlayerView player, String skillId) {
    SkillLineView line = CatalogIndex.line(player, skillId);
    return line == null ? 0L : line.knowledge();
  }

  public static int freePower(PlayerView player) {
    return player == null ? 0 : Math.max(0, player.header().powerMax() - player.header().powerUsed());
  }

  /** Requirements of {@code adaptation} the player does not meet, in declared order. */
  public static List<RequirementView> missing(PlayerView player, AdaptationView adaptation) {
    List<RequirementView> missing = new ArrayList<>();
    for (RequirementView requirement : adaptation.requirements()) {
      if (CatalogIndex.level(player, requirement.adaptationId()) < requirement.level()) {
        missing.add(requirement);
      }
    }
    return missing;
  }

  /** Whether learning up to {@code target} would be accepted, and what it costs. */
  public static LearnCheck learn(CatalogIndex catalog, PlayerView player, AdaptationView adaptation, int target) {
    return learn(catalog, player, adaptation, target, null);
  }

  /**
   * {@link #learn(CatalogIndex, PlayerView, AdaptationView, int)} for an original a mutated skill keeps at
   * {@code keptBy}'s level for free, or null for any other adaptation: the levels above it are paid as usual from the
   * mutated skill's knowledge, the first of them takes a slot, and the kept page is open whatever the chest rows show.
   */
  public static LearnCheck learn(CatalogIndex catalog, PlayerView player, AdaptationView adaptation, int target, KeptView keptBy) {
    int kept = floor(keptBy);
    int from = Math.max(kept, CatalogIndex.level(player, adaptation.id()));
    int to = Math.max(0, Math.min(target, adaptation.maxLevel()));
    boolean free = CatalogIndex.access(player).debug();
    long knowledge = knowledge(player, line(adaptation, keptBy));
    int freePower = freePower(player);
    int cost = free ? 0 : knowledgeCost(adaptation, from, to);
    int power = powerCost(adaptation, from - kept, to - kept);
    List<RequirementView> missing = missing(player, adaptation);
    LearnBlock block;
    if (!enabled(catalog, adaptation)) {
      block = LearnBlock.DISABLED;
    } else if (kept <= 0 && !catalog.shows(player, adaptation)) {
      block = LearnBlock.DENIED;
    } else if (to <= from) {
      block = LearnBlock.LEARNED;
    } else if (!missing.isEmpty()) {
      block = LearnBlock.REQUIREMENTS;
    } else if (!free && freePower < power) {
      block = LearnBlock.POWER;
    } else if (knowledge < cost) {
      block = LearnBlock.KNOWLEDGE;
    } else {
      block = LearnBlock.NONE;
    }
    return new LearnCheck(from, to, block, free, cost, power, knowledge, freePower, missing);
  }

  /** Whether going down to {@code target} would be accepted, and what it refunds. */
  public static UnlearnCheck unlearn(CatalogIndex catalog, PlayerView player, AdaptationView adaptation, int target) {
    return unlearn(catalog, player, adaptation, target, null);
  }

  /**
   * {@link #unlearn(CatalogIndex, PlayerView, AdaptationView, int)} for an original kept at {@code keptBy}'s level for
   * free: it never goes below that level, and only the levels above it refund.
   */
  public static UnlearnCheck unlearn(CatalogIndex catalog, PlayerView player, AdaptationView adaptation, int target, KeptView keptBy) {
    int kept = floor(keptBy);
    int from = Math.max(kept, CatalogIndex.level(player, adaptation.id()));
    int to = Math.max(kept, Math.max(0, target));
    PlayerAccess access = CatalogIndex.access(player);
    boolean refunded = access.refunds() && !access.debug();
    int refund = refunded && to < from ? refund(player, adaptation, to, from) : 0;
    List<AdaptationView> dependents = access.debug() ? List.of() : dependents(catalog, player, adaptation, to);
    UnlearnBlock block;
    if (!enabled(catalog, adaptation)) {
      block = UnlearnBlock.DISABLED;
    } else if (kept <= 0 && !catalog.shows(player, adaptation)) {
      block = UnlearnBlock.DENIED;
    } else if (to >= from) {
      block = UnlearnBlock.NOT_LEARNED;
    } else if (adaptation.permanent() && !access.debug()) {
      block = UnlearnBlock.PERMANENT;
    } else if (!dependents.isEmpty()) {
      block = UnlearnBlock.DEPENDENTS;
    } else {
      block = UnlearnBlock.NONE;
    }
    return new UnlearnCheck(from, to, block, refunded, refund, dependents);
  }

  /**
   * Learned adaptations whose requirement on {@code adaptation} would break if it went down to {@code target}. For a
   * masterwork group's entry, that is a requirement on any member from outside the group, and a learned member of
   * another group the player learns as one is reported as that group's entry.
   */
  public static List<AdaptationView> dependents(CatalogIndex catalog, PlayerView player, AdaptationView adaptation, int target) {
    MasterworkGroupView group = catalog.masterworkGroup(adaptation.id());
    List<String> required = group == null ? List.of(adaptation.id()) : group.members();
    List<AdaptationView> broken = new ArrayList<>();
    for (AdaptationView other : catalog.adaptations()) {
      if (other == adaptation || required.contains(other.id()) || CatalogIndex.level(player, other.id()) <= 0) {
        continue;
      }
      for (RequirementView requirement : other.requirements()) {
        if (required.contains(requirement.adaptationId()) && requirement.level() > target) {
          AdaptationView shown = shownEntry(catalog, player, other);
          if (!broken.contains(shown)) {
            broken.add(shown);
          }
          break;
        }
      }
    }
    return broken;
  }

  private static AdaptationView shownEntry(CatalogIndex catalog, PlayerView player, AdaptationView adaptation) {
    SkillView skill = catalog.skill(adaptation.skillId());
    MasterworkGroupView group = skill == null ? null : skill.masterworkGroupOf(adaptation.id());
    return group != null && catalog.grouped(player, skill.id()) ? group.entry() : adaptation;
  }

  /** How many adaptations of {@code skill}, counting a masterwork group once, the player can learn the next level of now. */
  public static int affordable(CatalogIndex catalog, PlayerView player, SkillView skill) {
    int count = 0;
    for (AdaptationView adaptation : catalog.entries(player, skill)) {
      if (nextAffordable(catalog, player, adaptation)) {
        count++;
      }
    }
    return count;
  }

  public static boolean nextAffordable(CatalogIndex catalog, PlayerView player, AdaptationView adaptation) {
    int level = CatalogIndex.level(player, adaptation.id());
    return level < adaptation.maxLevel() && learn(catalog, player, adaptation, level + 1).allowed();
  }

  /** The free level {@code keptBy} keeps an original at; 0 for null. */
  public static int floor(KeptView keptBy) {
    return keptBy == null ? 0 : keptBy.level();
  }

  /** The skill line an adaptation's knowledge comes from: the mutated skill's for a kept original, else its own skill's. */
  public static String line(AdaptationView adaptation, KeptView keptBy) {
    return keptBy == null ? adaptation.skillId() : keptBy.ownerId();
  }

  private static boolean enabled(CatalogIndex catalog, AdaptationView adaptation) {
    SkillView skill = catalog.skill(adaptation.skillId());
    return adaptation.enabled() && skill != null && skill.enabled();
  }

  private static int sum(List<Integer> perLevel, int from, int to) {
    long total = 0L;
    for (int level = Math.max(0, from); level < Math.min(to, perLevel.size()); level++) {
      total += Math.max(0, perLevel.get(level));
    }
    return (int) Math.min(Integer.MAX_VALUE, total);
  }

  public enum LearnBlock {
    NONE,
    DISABLED,
    DENIED,
    LEARNED,
    REQUIREMENTS,
    POWER,
    KNOWLEDGE
  }

  public enum UnlearnBlock {
    NONE,
    DISABLED,
    DENIED,
    NOT_LEARNED,
    PERMANENT,
    DEPENDENTS
  }

  /** A learn from {@code from} to {@code to}: its block, its cost ({@code free} in debug mode) and what the player has. */
  public record LearnCheck(int from, int to, LearnBlock block, boolean free, int knowledgeCost, int powerCost, long knowledge, int freePower,
               List<RequirementView> missing) {
    public LearnCheck {
      Objects.requireNonNull(block, "block");
      missing = List.copyOf(missing);
    }

    public boolean allowed() {
      return block == LearnBlock.NONE;
    }

    public long knowledgeShort() {
      return Math.max(0L, knowledgeCost - knowledge);
    }

    public int powerShort() {
      return Math.max(0, powerCost - freePower);
    }
  }

  /**
   * An unlearn from {@code from} down to {@code to}: its block, its refund ({@code refunded} false when the server pays
   * none) and the adaptations that need it.
   */
  public record UnlearnCheck(int from, int to, UnlearnBlock block, boolean refunded, int refund, List<AdaptationView> dependents) {
    public UnlearnCheck {
      Objects.requireNonNull(block, "block");
      dependents = List.copyOf(dependents);
    }

    public boolean allowed() {
      return block == UnlearnBlock.NONE;
    }
  }
}
