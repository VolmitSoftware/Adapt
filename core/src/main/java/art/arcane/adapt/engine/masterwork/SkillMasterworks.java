package art.arcane.adapt.engine.masterwork;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptLog;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.engine.mutation.MutatedSkill;
import art.arcane.adapt.engine.player.ProgressEvents;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Masterworks one skill of a player, and removes a masterwork for an admin or in debug mode. A masterwork is a stage
 * a single skill reaches at the mutation level: it keeps every adaptation, has no limit, and rules out mutating that
 * skill, as a skill in a mutation rules out masterworking it.
 */
public final class SkillMasterworks {
  public enum Result {
    MASTERWORKED,
    UNKNOWN_SKILL,
    UNAVAILABLE_SKILL,
    MUTATED,
    ALREADY_MASTERWORKED,
    LEVEL_TOO_LOW,
    CANCELLED
  }

  public enum Removal {
    UNMASTERWORKED,
    NOT_MASTERWORKED,
    CANCELLED
  }

  private SkillMasterworks() {
  }

  /**
   * Whether the player may masterwork the skill; {@link Result#MASTERWORKED} when every rule passes. A mutated skill
   * and a skill in one of the player's mutations are refused, and the skill needs the mutation level, which debug mode
   * lifts.
   */
  public static Result check(PlayerData data, Skill<?> skill, AdaptConfig.Mutations config) {
    if (skill == null) {
      return Result.UNKNOWN_SKILL;
    }
    if (skill instanceof MutatedSkill || data.mutationOf(SkillHost.lineKey(skill)) != null) {
      return Result.MUTATED;
    }
    if (data.isMasterworked(skill.getId())) {
      return Result.ALREADY_MASTERWORKED;
    }
    if (!data.inDebugMode() && level(data, skill) < config.getRequiredSkillLevel()) {
      return Result.LEVEL_TOO_LOW;
    }
    return Result.MASTERWORKED;
  }

  /**
   * Masterworks the skill when {@link #check} allows it and no listener cancels, then tells the skill and each of its
   * adaptations and plays the {@link MasterworkMoment}. Nothing is unlearned or refunded.
   */
  public static Result masterwork(PlayerData data, Skill<?> skill) {
    Result result = check(data, skill, AdaptConfig.get().getMutations());
    if (result != Result.MASTERWORKED) {
      return result;
    }
    if (!ProgressEvents.masterwork(data.ownerPlayer(), skill.getId())) {
      return Result.CANCELLED;
    }
    data.addMasterwork(skill.getId());
    PlayerRef player = data.ownerPlayer();
    changed(player, skill, true);
    MasterworkMoment.celebrate(player, skill, false);
    return Result.MASTERWORKED;
  }

  /**
   * Removes the masterwork of {@code skill}, registered or not. For a registered skill its Masteries and capstone go
   * and their knowledge comes back ({@link Masteries#release}), the perk's glyphs leave the player's HUD, and the skill
   * and each of its adaptations are told so they drop what the perk held. The bonus levels go with the masterwork, and the skill can
   * be mutated again.
   */
  public static Removal unmasterwork(PlayerData data, Id skill) {
    if (skill == null || !data.isMasterworked(skill)) {
      return Removal.NOT_MASTERWORKED;
    }
    if (!ProgressEvents.unmasterwork(data.ownerPlayer(), skill)) {
      return Removal.CANCELLED;
    }
    data.removeMasterwork(skill);
    Skill<?> found = registered(skill);
    PlayerRef player = data.ownerPlayer();
    if (found != null) {
      Masteries.release(data, found);
      if (player != null) {
        for (HudGlyph glyph : HudGlyph.values()) {
          HudStatus.clearPerk(player.uuid(), found, glyph);
        }
      }
    }
    changed(player, found, false);
    return Removal.UNMASTERWORKED;
  }

  /** Removes every masterwork the player holds, each as {@link #unmasterwork} does; returns the ones removed. */
  public static List<Id> unmasterworkAll(PlayerData data) {
    List<Id> removed = new ArrayList<>();
    for (Id skill : data.getMasterworks()) {
      if (unmasterwork(data, skill) == Removal.UNMASTERWORKED) {
        removed.add(skill);
      }
    }
    return removed;
  }

  /** The player's masterworked skill a name points at, a bare name in the {@code adapt} namespace; null for none. */
  public static Id masterworkNamed(PlayerData data, String skill) {
    Id id = skill == null ? null : Id.tryParseAdapt(skill.trim().toLowerCase(Locale.ROOT));
    return id != null && data.isMasterworked(id) ? id : null;
  }

  /**
   * Whether the online player masterworked {@code skill}: one map lookup and one set lookup, no allocation, safe on
   * any thread. False while the player's data is not loaded.
   */
  public static boolean masterworked(PlayerRef player, Id skill) {
    PlayerData data = loaded(player);
    return data != null && data.isMasterworked(skill);
  }

  /** The online player's loaded data; null while it is not loaded. One map lookup, safe on any thread. */
  static PlayerData loaded(PlayerRef player) {
    AdaptCore core = player == null ? null : AdaptCore.current();
    AdaptServer server = core == null ? null : core.getAdaptServer();
    AdaptPlayer adaptPlayer = server == null ? null : server.getOnlineAdaptPlayer(player.uuid());
    return adaptPlayer == null ? null : adaptPlayer.getData();
  }

  /**
   * The levels a learned adaptation acts above its learned level for this player: the configured bonus when its skill
   * is masterworked, else 0.
   */
  public static int bonusLevels(PlayerData data, Adaptation<?> adaptation) {
    return data.isMasterworked(adaptation.getSkillId()) ? AdaptConfig.get().getMasterwork().getBonusLevels() : 0;
  }

  /**
   * {@code level} raised by the masterwork bonus when the adaptation's skill is masterworked, up to the bonus past the
   * adaptation's max level, or up to the max level when it does not scale past it: the level its effects, and the
   * unlocks and settings that pick between them, act at. 0 or less stays as it is. The active level applies it outside
   * its cache so a masterwork shows on the next query.
   */
  public static int effectLevel(PlayerData data, Adaptation<?> adaptation, int level) {
    if (level <= 0) {
      return level;
    }
    return level + raisedLevels(data, adaptation, level);
  }

  /**
   * The levels the bonus adds to an adaptation learned at {@code level}: all of them when it scales past its max level,
   * else only up to its max level.
   */
  public static int raisedLevels(PlayerData data, Adaptation<?> adaptation, int level) {
    int bonus = bonusLevels(data, adaptation);
    return adaptation.scalesPastMaxLevel() ? bonus : Math.max(0, Math.min(bonus, adaptation.getMaxLevel() - level));
  }

  /** Tells the skill and each of its adaptations that what the player holds of its masterwork changed. */
  static void changed(PlayerRef player, Skill<?> skill, boolean masterworked) {
    if (player == null || skill == null) {
      return;
    }
    tell(skill, () -> skill.onMasterworkChanged(player, masterworked));
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      tell(adaptation, () -> adaptation.onMasterworkChanged(player, masterworked));
    }
  }

  /** Runs one content callback; a failing one is logged so the others still run. */
  private static void tell(Object component, Runnable callback) {
    try {
      callback.run();
    } catch (RuntimeException failure) {
      AdaptLog.error("onMasterworkChanged failed in " + component, failure);
    }
  }

  static Skill<?> registered(Id skill) {
    AdaptCore core = AdaptCore.current();
    AdaptServer server = core == null ? null : core.getAdaptServer();
    return server == null ? null : server.getSkillRegistry().getSkill(skill);
  }

  private static int level(PlayerData data, Skill<?> skill) {
    PlayerSkillLine line = data.getSkillLineNullable(SkillHost.lineKey(skill));
    return line == null ? 0 : line.getLevel();
  }
}
