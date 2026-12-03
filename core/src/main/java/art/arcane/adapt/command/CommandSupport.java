package art.arcane.adapt.command;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.engine.player.EnginePlayerProfile;
import art.arcane.adapt.engine.player.EngineSkillProgress;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.CommandRuntimeMessages;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.command.FConst;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/** What the Adapt commands share: who a command acts on, that player's profile, the skill lines and on/off words. */
final class CommandSupport {
  static final String ALL = "all";
  static final String TOGGLE = "toggle";

  private CommandSupport() {
  }

  /** The named player, else the sender; null after telling a console sender to name one. */
  static PlayerRef targetPlayer(PlayerRef player, CommandSource sender) {
    if (player != null) {
      return player;
    }
    PlayerRef own = sender.player().orElse(null);
    if (own == null) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.PLAYER_REQUIRED_FROM_CONSOLE)).send(sender);
    }
    return own;
  }

  /** The loaded profile of {@code player}; null after telling the sender Adapt is not ready for them. */
  static EnginePlayerProfile readyProfile(PlayerRef player, CommandSource sender) {
    EnginePlayerProfile profile = AdaptCore.current() == null ? null : PlayerApi.directory().profile(player);
    if (profile != null && profile.isReady()) {
      return profile;
    }
    CommandTargetExecutor.send(sender, FConst.error(AdaptLanguage.text(CommandRuntimeMessages.ADAPT_SERVER_NOT_READY)));
    return null;
  }

  static SkillRegistry registry() {
    return AdaptCore.get().getAdaptServer().getSkillRegistry();
  }

  /**
   * The skill lines a skill-or-all argument names, by the name the sender sees, with the skill that reaches each:
   * {@code named} alone, or for null every enabled line of the player once. The two parents of a mutation share one
   * line, saved under the mutation key and reached through the first of them.
   */
  static Map<String, Id> skillLines(EnginePlayerProfile profile, Skill<?> named) {
    if (named != null) {
      return Map.of(SkillHost.lineKey(named), named.getId());
    }
    PlayerData data = profile.runtime().getData();
    Map<String, Id> lines = new LinkedHashMap<>();
    for (Skill<?> skill : registry().getSkills()) {
      lines.putIfAbsent(data.lineIdFor(SkillHost.lineKey(skill)), skill.getId());
    }
    return lines;
  }

  /** Applies {@code change} to each line one at a time, each in its own failure boundary; an unavailable line fails. */
  static void eachLine(EnginePlayerProfile profile, Map<String, Id> lines, BulkResult result,
                       Consumer<EngineSkillProgress> change) {
    for (Map.Entry<String, Id> line : lines.entrySet()) {
      result.run(line.getKey(), () -> {
        EngineSkillProgress progress = profile.skill(line.getValue());
        if (!progress.isAvailable()) {
          return AdaptLanguage.text(CommandRuntimeMessages.REASON_UNAVAILABLE);
        }
        change.accept(progress);
        return null;
      });
    }
  }

  /** An on/off argument: on, off, or the other state for {@code toggle}. */
  enum Toggle {
    ON,
    OFF,
    FLIP;

    /** The state asked for, given the current one. */
    boolean from(boolean current) {
      return this == FLIP ? !current : this == ON;
    }

    /** The state a typed word names, or null for a word that names none. */
    static Toggle parse(String typed) {
      String word = typed == null ? TOGGLE : typed.trim().toLowerCase(Locale.ROOT);
      return switch (word) {
        case TOGGLE -> FLIP;
        case "true", "on", "yes", "enabled" -> ON;
        case "false", "off", "no", "disabled" -> OFF;
        default -> null;
      };
    }
  }
}
