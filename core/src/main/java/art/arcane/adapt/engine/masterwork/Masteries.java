package art.arcane.adapt.engine.masterwork;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.client.view.MasterworkGains;
import art.arcane.adapt.engine.mutation.MutatedSkill;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.world.PlayerAdaptation;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;

/**
 * The {@link Mastery} rules. A player who masterworked a skill buys each of its Masteries once, for knowledge of that
 * skill. A bought Mastery holds its learned members in one power slot and turns on its joint effect. The skill's
 * capstone upgrades its masterwork perk and needs every Mastery.
 */
public final class Masteries {
  public enum Purchase {
    BOUGHT,
    NOT_MASTERWORKED,
    ALREADY_BOUGHT,
    MASTERIES_MISSING,
    KNOWLEDGE_MISSING,
    UNAVAILABLE
  }

  private Masteries() {
  }

  /** The Mastery of {@code skill} that holds {@code adaptation}; null when none does. */
  public static Mastery groupOf(Skill<?> skill, Id adaptation) {
    if (skill == null) {
      return null;
    }
    for (Mastery mastery : skill.getMasteries()) {
      if (mastery.members().contains(adaptation)) {
        return mastery;
      }
    }
    return null;
  }

  /** The Mastery of {@code skill} with id {@code mastery}; null when it declares none. */
  public static Mastery group(Skill<?> skill, Id mastery) {
    if (skill == null) {
      return null;
    }
    for (Mastery declared : skill.getMasteries()) {
      if (declared.id().equals(mastery)) {
        return declared;
      }
    }
    return null;
  }

  /**
   * The Masteries of {@code skill} this server offers: those with two members registered and enabled and, when they
   * name carriers, one of those. Without them, as with spear adaptations before spears, a Mastery would be bought inert.
   */
  public static List<Mastery> offered(Skill<?> skill) {
    List<Mastery> offered = new ArrayList<>(skill.getMasteries().size());
    for (Mastery mastery : skill.getMasteries()) {
      if (offered(skill, mastery)) {
        offered.add(mastery);
      }
    }
    return offered;
  }

  /** Whether this server offers {@code mastery} of {@code skill}; see {@link #offered(Skill)}. */
  public static boolean offered(Skill<?> skill, Mastery mastery) {
    List<Adaptation<?>> members = members(skill, mastery);
    if (members.size() < 2) {
      return false;
    }
    if (mastery.carriers().isEmpty()) {
      return true;
    }
    for (Adaptation<?> member : members) {
      if (mastery.carriers().contains(member.getId())) {
        return true;
      }
    }
    return false;
  }

  /** The Mastery the player bought that holds {@code adaptation}; null when it takes a power slot of its own. */
  public static Mastery boughtOf(PlayerData data, Adaptation<?> adaptation) {
    Skill<?> skill = adaptation == null ? null : adaptation.getSkill();
    if (data == null || skill == null || skill instanceof MutatedSkill || !data.isMasterworked(skill.getId())) {
      return null;
    }
    Mastery mastery = groupOf(skill, adaptation.getId());
    return mastery != null && data.hasMastery(mastery.id()) ? mastery : null;
  }

  /** The enabled members of {@code mastery} that {@code skill} registered, in the Mastery's order. */
  public static List<Adaptation<?>> members(Skill<?> skill, Mastery mastery) {
    List<Adaptation<?>> members = new ArrayList<>(mastery.members().size());
    for (Id id : mastery.members()) {
      for (Adaptation<?> adaptation : skill.getAdaptations()) {
        if (adaptation.getId().equals(id) && adaptation.isEnabled()) {
          members.add(adaptation);
        }
      }
    }
    return members;
  }

  /** The members that share a power slot with {@code adaptation}, itself included; empty when it has its own slot. */
  public static List<Adaptation<?>> slotMembers(PlayerData data, Adaptation<?> adaptation) {
    Mastery mastery = boughtOf(data, adaptation);
    return mastery == null ? List.of() : members(adaptation.getSkill(), mastery);
  }

  /**
   * The power slots raising {@code adaptation} from {@code current} to {@code target} takes, negative for the slots
   * lowering it frees: none while another held member of its bought Mastery keeps their shared slot.
   */
  public static int powerCost(PlayerData data, Adaptation<?> adaptation, int target, int current) {
    int cost = adaptation.getPowerCostFor(target, current);
    if (cost == 0) {
      return 0;
    }
    List<Adaptation<?>> members = slotMembers(data, adaptation);
    PlayerSkillLine line = members.isEmpty() ? null : data.getSkillLineNullable(SkillHost.lineKey(adaptation.getSkill()));
    for (Adaptation<?> member : members) {
      PlayerAdaptation held = member == adaptation || line == null ? null : line.getAdaptation(member.getId().toString());
      if (held != null && !held.isRegionGranted() && held.getLevel() > 0) {
        return 0;
      }
    }
    return cost;
  }

  /**
   * Whether the online player holds {@code mastery} of {@code skill}: the skill is masterworked and the Mastery
   * bought. Two set lookups, no allocation, safe on any thread. False while the player's data is not loaded.
   */
  public static boolean active(PlayerRef player, Id skill, Id mastery) {
    PlayerData data = SkillMasterworks.loaded(player);
    return data != null && data.isMasterworked(skill) && data.hasMastery(mastery);
  }

  /** Whether the online player bought the capstone of the masterworked {@code skill}; as cheap as {@link #active}. */
  public static boolean capstone(PlayerRef player, Id skill) {
    PlayerData data = SkillMasterworks.loaded(player);
    return data != null && data.isMasterworked(skill) && data.hasCapstone(skill);
  }

  /** Whether the player may buy {@code mastery}; {@link Purchase#BOUGHT} when every rule passes. Debug mode lifts the price. */
  public static Purchase check(PlayerData data, Skill<?> skill, Mastery mastery) {
    if (skill == null || mastery == null || skill instanceof MutatedSkill || group(skill, mastery.id()) == null
        || !offered(skill, mastery)) {
      return Purchase.UNAVAILABLE;
    }
    if (!data.isMasterworked(skill.getId())) {
      return Purchase.NOT_MASTERWORKED;
    }
    if (data.hasMastery(mastery.id())) {
      return Purchase.ALREADY_BOUGHT;
    }
    return affords(data, skill, masteryCost()) ? Purchase.BOUGHT : Purchase.KNOWLEDGE_MISSING;
  }

  /** Buys {@code mastery} when {@link #check} allows it: takes the knowledge, tells the skill and plays the {@link MasteryMoment}. */
  public static Purchase buy(PlayerData data, Skill<?> skill, Mastery mastery) {
    Purchase result = check(data, skill, mastery);
    if (result != Purchase.BOUGHT) {
      return result;
    }
    data.addMastery(mastery.id(), pay(data, skill, masteryCost()));
    PlayerRef player = data.ownerPlayer();
    SkillMasterworks.changed(player, skill, true);
    MasteryMoment.bought(skill, mastery, player, complete(data, skill));
    return Purchase.BOUGHT;
  }

  /** Whether {@code skill} offers a capstone: it offers Masteries and its bundle declares a {@code masterwork_capstone} text. */
  public static boolean hasCapstone(Skill<?> skill) {
    return skill != null && !(skill instanceof MutatedSkill) && !offered(skill).isEmpty() && !capstoneText(skill).isEmpty();
  }

  /** Whether the player may buy the capstone of {@code skill}; {@link Purchase#BOUGHT} when every rule passes. */
  public static Purchase checkCapstone(PlayerData data, Skill<?> skill) {
    if (!hasCapstone(skill)) {
      return Purchase.UNAVAILABLE;
    }
    if (!data.isMasterworked(skill.getId())) {
      return Purchase.NOT_MASTERWORKED;
    }
    if (data.hasCapstone(skill.getId())) {
      return Purchase.ALREADY_BOUGHT;
    }
    if (!complete(data, skill)) {
      return Purchase.MASTERIES_MISSING;
    }
    return affords(data, skill, capstoneCost()) ? Purchase.BOUGHT : Purchase.KNOWLEDGE_MISSING;
  }

  /** Buys the capstone of {@code skill} when {@link #checkCapstone} allows it, as {@link #buy} does a Mastery. */
  public static Purchase buyCapstone(PlayerData data, Skill<?> skill) {
    Purchase result = checkCapstone(data, skill);
    if (result != Purchase.BOUGHT) {
      return result;
    }
    data.addCapstone(skill.getId(), pay(data, skill, capstoneCost()));
    PlayerRef player = data.ownerPlayer();
    SkillMasterworks.changed(player, skill, true);
    MasteryMoment.capstone(skill, player);
    return Purchase.BOUGHT;
  }

  /** Where {@code purchase}, the answer of {@link #check} or {@link #checkCapstone}, leaves the Mastery or capstone. */
  public static MasterworkGains.State state(Purchase purchase) {
    return switch (purchase) {
      case BOUGHT -> MasterworkGains.State.AVAILABLE;
      case ALREADY_BOUGHT -> MasterworkGains.State.BOUGHT;
      case KNOWLEDGE_MISSING -> MasterworkGains.State.KNOWLEDGE;
      case MASTERIES_MISSING -> MasterworkGains.State.MASTERIES;
      case NOT_MASTERWORKED, UNAVAILABLE -> MasterworkGains.State.LOCKED;
    };
  }

  /** Whether the player bought every Mastery {@code skill} offers. */
  public static boolean complete(PlayerData data, Skill<?> skill) {
    for (Mastery mastery : offered(skill)) {
      if (!data.hasMastery(mastery.id())) {
        return false;
      }
    }
    return true;
  }

  /** Knowledge one Mastery costs. */
  public static int masteryCost() {
    return AdaptConfig.get().getMasterwork().getMasteryCost();
  }

  /** Knowledge a capstone costs. */
  public static int capstoneCost() {
    return AdaptConfig.get().getMasterwork().getCapstoneCost();
  }

  /** The Mastery's joint effect, with its values filled in; empty when no bundle declares it. */
  public static String perk(Skill<?> skill, Mastery mastery) {
    return SkillHost.of(skill).masteryPerk(mastery);
  }

  /** What the capstone of {@code skill} adds to its perk, with its values filled in; empty when no bundle declares it. */
  public static String capstoneText(Skill<?> skill) {
    return SkillHost.of(skill).masterworkCapstone();
  }

  /**
   * Gives a player whose data predates bought Masteries the {@link Mastery#inherited} ones of every skill they
   * masterworked, at no cost: those were theirs under the rules their data was saved by.
   */
  public static void inherit(PlayerData data) {
    for (Id masterworked : data.getMasterworks()) {
      Skill<?> skill = SkillMasterworks.registered(masterworked);
      if (skill == null) {
        continue;
      }
      for (Mastery mastery : offered(skill)) {
        if (mastery.inherited() && !data.hasMastery(mastery.id())) {
          data.addMastery(mastery.id(), 0);
        }
      }
    }
  }

  /**
   * Takes back the Masteries and the capstone of a skill whose masterwork is being undone, and returns the knowledge
   * the player paid for them to the skill's line.
   */
  public static void release(PlayerData data, Skill<?> skill) {
    long refund = data.removeCapstone(skill.getId());
    for (Mastery mastery : skill.getMasteries()) {
      refund += data.removeMastery(mastery.id());
    }
    PlayerSkillLine line = data.getSkillLineNullable(SkillHost.lineKey(skill));
    if (line != null && refund > 0L) {
      line.giveKnowledge(refund);
    }
  }

  private static boolean affords(PlayerData data, Skill<?> skill, int cost) {
    PlayerSkillLine line = data.getSkillLineNullable(SkillHost.lineKey(skill));
    return data.inDebugMode() || (line != null && line.getKnowledge() >= cost);
  }

  /** Takes {@code cost} knowledge of {@code skill} unless debug mode lifts it; returns what was paid. */
  private static int pay(PlayerData data, Skill<?> skill, int cost) {
    if (data.inDebugMode()) {
      return 0;
    }
    data.getSkillLineNullable(SkillHost.lineKey(skill)).spendKnowledge(cost);
    return cost;
  }
}
