package art.arcane.adapt.engine.masterwork;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationRequirement;
import art.arcane.adapt.api.content.MasterworkGroup;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.text.TextKeys;
import art.arcane.adapt.client.view.MasterworkGroupView;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.MasterworkMessages;
import art.arcane.adapt.engine.adaptation.AdaptationHost;
import art.arcane.adapt.engine.adaptation.AdaptationLearningTransaction;
import art.arcane.adapt.engine.mutation.MutatedSkill;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.world.PlayerAdaptation;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.format.C;
import art.arcane.volmlib.util.format.Form;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The {@link MasterworkGroup} rules of a masterworked skill. Members keep their own stored levels: a group's level is
 * the highest of them, each member is held at the lower of that level and its max, a group level costs what its
 * dearest member charges for it, and the group takes one power slot.
 */
public final class MasterworkGroups {
  private MasterworkGroups() {
  }

  /** Whether the player learns {@code skill}'s groups as one: the skill declares groups and the player masterworked it. */
  public static boolean grouped(PlayerData data, Skill<?> skill) {
    return data != null && skill != null && !(skill instanceof MutatedSkill) && !skill.getMasterworkGroups().isEmpty()
        && data.isMasterworked(skill.getId());
  }

  /** The group of {@code skill} that holds {@code adaptation}; null when none does. */
  public static MasterworkGroup groupOf(Skill<?> skill, Id adaptation) {
    if (skill == null) {
      return null;
    }
    for (MasterworkGroup group : skill.getMasterworkGroups()) {
      if (group.members().contains(adaptation)) {
        return group;
      }
    }
    return null;
  }

  /** The group of {@code skill} with id {@code group}; null when it declares none. */
  public static MasterworkGroup group(Skill<?> skill, Id group) {
    if (skill == null) {
      return null;
    }
    for (MasterworkGroup declared : skill.getMasterworkGroups()) {
      if (declared.id().equals(group)) {
        return declared;
      }
    }
    return null;
  }

  /** The group the player learns {@code adaptation} through; null when the player learns it alone. */
  public static MasterworkGroup activeGroupOf(PlayerData data, Adaptation<?> adaptation) {
    Skill<?> skill = adaptation == null ? null : adaptation.getSkill();
    return grouped(data, skill) ? groupOf(skill, adaptation.getId()) : null;
  }

  /** The enabled members of {@code group} that {@code skill} registered, in the group's order. */
  public static List<Adaptation<?>> members(Skill<?> skill, MasterworkGroup group) {
    List<Adaptation<?>> members = new ArrayList<>(group.members().size());
    for (Id id : group.members()) {
      for (Adaptation<?> adaptation : skill.getAdaptations()) {
        if (adaptation.getId().equals(id) && adaptation.isEnabled()) {
          members.add(adaptation);
        }
      }
    }
    return members;
  }

  /** The members the player learns together with {@code adaptation}, itself included; empty when it is learned alone. */
  public static List<Adaptation<?>> activeMembers(PlayerData data, Adaptation<?> adaptation) {
    MasterworkGroup group = activeGroupOf(data, adaptation);
    return group == null ? List.of() : members(adaptation.getSkill(), group);
  }

  /** The highest max level among {@code members}. */
  public static int maxLevel(List<Adaptation<?>> members) {
    int max = 0;
    for (Adaptation<?> member : members) {
      max = Math.max(max, member.getMaxLevel());
    }
    return max;
  }

  /** The group's level: the highest paid level among {@code members}. */
  public static int level(PlayerSkillLine line, List<Adaptation<?>> members) {
    int level = 0;
    for (Adaptation<?> member : members) {
      level = Math.max(level, paidLevel(line, member));
    }
    return level;
  }

  /** The level of {@code group} for the player: the highest paid level among its members; 0 without a skill line. */
  public static int level(PlayerData data, Skill<?> skill, MasterworkGroup group) {
    return level(data.getSkillLineNullable(SkillHost.lineKey(skill)), members(skill, group));
  }

  /** The member that pays for group level {@code level}: the dearest one reaching it, the first on a tie; null for none. */
  public static Adaptation<?> payer(List<Adaptation<?>> members, int level) {
    Adaptation<?> payer = null;
    int cost = -1;
    for (Adaptation<?> member : members) {
      if (member.getMaxLevel() >= level && member.getCostFor(level) > cost) {
        payer = member;
        cost = member.getCostFor(level);
      }
    }
    return payer;
  }

  /** Knowledge for group level {@code level}: what its dearest member charges for it. */
  public static int costFor(List<Adaptation<?>> members, int level) {
    Adaptation<?> payer = payer(members, level);
    return payer == null ? 0 : payer.getCostFor(level);
  }

  /** Knowledge to raise the group from {@code fromLevel} to {@code level}. */
  public static int costFor(List<Adaptation<?>> members, int level, int fromLevel) {
    long total = 0L;
    for (int step = fromLevel + 1; step <= level; step++) {
      total += costFor(members, step);
    }
    return (int) Math.min(Integer.MAX_VALUE, total);
  }

  /**
   * The knowledge an unlearn gives back when the group drops to {@code level}: the levels each member was paid for above
   * it, so a level bought for a member before the masterwork refunds in full and a level a member was raised to for free
   * refunds nothing.
   */
  public static int refundFor(PlayerSkillLine line, List<Adaptation<?>> members, int level) {
    long refund = 0L;
    for (Adaptation<?> member : members) {
      PlayerAdaptation held = line == null ? null : line.getAdaptation(member.getId().toString());
      if (held != null && !held.isRegionGranted()) {
        refund += AdaptationHost.refundCostFor(member, held, Math.min(level, held.getLevel()), held.getLevel());
      }
    }
    return (int) Math.min(Integer.MAX_VALUE, refund);
  }

  /** {@link #refundFor} for every level below the group's own, index 0 for unlearning it all; empty when it is not learned. */
  public static List<Integer> refunds(PlayerSkillLine line, List<Adaptation<?>> members) {
    int current = level(line, members);
    List<Integer> refunds = new ArrayList<>(current);
    for (int level = 0; level < current; level++) {
      refunds.add(refundFor(line, members, level));
    }
    return refunds;
  }

  /** Whether learning the group cannot be undone: any of {@code members} is permanent. */
  public static boolean permanent(List<Adaptation<?>> members) {
    for (Adaptation<?> member : members) {
      if (member.isPermanent()) {
        return true;
      }
    }
    return false;
  }

  /**
   * What the group needs from adaptations outside it: every member's requirements on non-members, the highest level
   * per adaptation, in the order first seen.
   */
  public static List<AdaptationRequirement> requirements(List<Adaptation<?>> members) {
    List<Id> ids = new ArrayList<>(members.size());
    for (Adaptation<?> member : members) {
      ids.add(member.getId());
    }
    Map<Id, Integer> levels = new LinkedHashMap<>();
    for (Adaptation<?> member : members) {
      for (AdaptationRequirement requirement : member.getRequirements()) {
        if (!ids.contains(requirement.adaptation())) {
          levels.merge(requirement.adaptation(), requirement.level(), Math::max);
        }
      }
    }
    List<AdaptationRequirement> requirements = new ArrayList<>(levels.size());
    for (Map.Entry<Id, Integer> entry : levels.entrySet()) {
      requirements.add(new AdaptationRequirement(entry.getKey(), entry.getValue()));
    }
    return requirements;
  }

  /** What the group is, from {@code <skill key>.masterwork_group_about.<group>}; empty when no bundle declares it. */
  public static String about(Skill<?> skill, MasterworkGroup group) {
    return SkillHost.optionalText(TextKeys.skill(skill.getId()) + ".masterwork_group_about." + key(group));
  }

  /** The passive the group gives, with its values filled in; empty when no bundle declares it. */
  public static String perk(Skill<?> skill, MasterworkGroup group) {
    return SkillHost.of(skill).masterworkGroupPerk(group);
  }

  /** The group's perk under its label ("Perk: ..."); empty when it has none. */
  public static String perkLine(Skill<?> skill, MasterworkGroup group) {
    String perk = perk(skill, group);
    return perk.isEmpty() ? "" : AdaptLanguage.text(MasterworkMessages.PERK) + ": " + perk;
  }

  /** The last segment of the group's id, which names its texts. */
  private static String key(MasterworkGroup group) {
    String path = group.id().path();
    return path.substring(path.lastIndexOf('/') + 1);
  }

  /**
   * What level {@code level} of the group gives each member, in the group's order: a heading with the member's name
   * and the level it moves from and to, then that level's stat lines, each led by its sign or note mark. A member
   * already at its max level has only its heading, with the level it stays at.
   */
  public static List<String> levelLines(List<Adaptation<?>> members, int level) {
    List<String> lines = new ArrayList<>();
    for (Adaptation<?> member : members) {
      String name = C.stripColor(member.getShortName());
      int max = member.getMaxLevel();
      if (level > max) {
        lines.add(name + " " + Form.toRoman(max));
        continue;
      }
      lines.add(level <= 1 ? name + " " + Form.toRoman(1) : name + " " + Form.toRoman(level - 1) + " \u00bb " + Form.toRoman(level));
      StatLines stats = new StatLines();
      member.addLevelStats(level, stats);
      for (String stat : stats.lines()) {
        lines.add(heading(stat) ? "+ " + stat : stat);
      }
    }
    return lines;
  }

  /** Whether {@code line} of {@link #levelLines} is a member's heading and not one of its stats. */
  public static boolean heading(String line) {
    return MasterworkGroupView.heading(C.stripColor(line));
  }

  /** The names of {@code skill}'s groups in the current language, comma separated. */
  public static String names(Skill<?> skill) {
    List<String> names = new ArrayList<>(skill.getMasterworkGroups().size());
    for (MasterworkGroup group : skill.getMasterworkGroups()) {
      names.add(group.label().resolve());
    }
    return String.join(", ", names);
  }

  /**
   * Starts each group of a skill the player just masterworked at its members' highest paid level and raises every
   * member to it, capped at its max level. The raised levels are granted: they cost nothing and refund nothing.
   */
  public static void align(PlayerData data, Skill<?> skill) {
    if (!grouped(data, skill)) {
      return;
    }
    PlayerSkillLine line = data.getSkillLineNullable(SkillHost.lineKey(skill));
    if (line == null) {
      return;
    }
    for (MasterworkGroup group : skill.getMasterworkGroups()) {
      List<Adaptation<?>> members = members(skill, group);
      int level = level(line, members);
      for (Adaptation<?> member : members) {
        PlayerAdaptation stored = line.getAdaptation(member.getId().toString());
        int paid = paidLevel(line, member);
        int target = Math.min(level, member.getMaxLevel());
        if (target > paid && (stored == null || !stored.isRegionGranted())) {
          line.setAdaptation(member, target);
          line.markGrantedLevels(member, paid, target, true);
          line.markGroupLevels(member, paid, target);
        }
      }
    }
  }

  /**
   * Takes back what the groups of a skill gave a player whose masterwork of it is being undone: each member drops to
   * the levels it held on its own, and the knowledge and the money it paid for levels above them come back in full.
   */
  public static void release(PlayerData data, Skill<?> skill) {
    PlayerSkillLine line = skill == null ? null : data.getSkillLineNullable(SkillHost.lineKey(skill));
    if (line == null) {
      return;
    }
    for (MasterworkGroup group : skill.getMasterworkGroups()) {
      for (Adaptation<?> member : members(skill, group)) {
        PlayerAdaptation held = line.getAdaptation(member.getId().toString());
        if (held == null || held.isRegionGranted()) {
          continue;
        }
        int own = 0;
        while (own < held.getLevel() && !held.isGroupLevel(own + 1)) {
          own++;
        }
        long paid = 0L;
        for (int level = own + 1; level <= held.getLevel(); level++) {
          if (!held.isGroupLevel(level) && !held.isGrantedLevel(level)) {
            paid += member.getCostFor(level);
          }
        }
        if (own < held.getLevel()) {
          AdaptationLearningTransaction.refundReceipts(member, line, own, held.getLevel(), data.ownerPlayer());
          line.setAdaptation(member, own);
          line.giveKnowledge(paid);
        }
      }
    }
  }

  private static int paidLevel(PlayerSkillLine line, Adaptation<?> member) {
    PlayerAdaptation stored = line == null ? null : line.getAdaptation(member.getId().toString());
    return stored == null || stored.isRegionGranted() ? 0 : Math.max(0, stored.getLevel());
  }
}
