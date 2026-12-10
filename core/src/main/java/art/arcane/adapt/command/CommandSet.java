package art.arcane.adapt.command;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.player.LearnOptions;
import art.arcane.adapt.api.player.LearnResult;
import art.arcane.adapt.api.player.SkillProgress;
import art.arcane.adapt.engine.adaptation.AdaptationRequirements;
import art.arcane.adapt.engine.player.EnginePlayerProfile;
import art.arcane.adapt.engine.player.EngineSkillProgress;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.CommandRuntimeMessages;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.command.FConst;
import art.arcane.adapt.util.director.context.AdaptationListingHandler;
import art.arcane.adapt.util.director.specialhandlers.NullablePlayerHandler;
import art.arcane.volmlib.util.director.DirectorOrigin;
import art.arcane.volmlib.util.director.annotations.Director;
import art.arcane.volmlib.util.director.annotations.Param;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;
import static art.arcane.volmlib.util.localization.MessageArgument.untrusted;

@CommandPermission("adapt.determine")
@Director(name = "set", origin = DirectorOrigin.BOTH, description = "Set a player's skill or adaptation level", descriptionKey = "adapt.command.help.set")
public class CommandSet {
  private static final int MAXIMUM_LEVEL = 100;

  @Director(description = "Set the level of one or all of a player's skill lines", descriptionKey = "adapt.command.help.set_skill")
  public void skill(
      @Param(description = "A skill, or all", descriptionKey = "adapt.command.help.skill_or_all")
      AdaptationListingHandler.SkillOrAll skill,
      @Param(description = "Level between 0 and 100", descriptionKey = "adapt.command.help.level_between_0_and_100")
      int level,
      @Param(description = "Target player, defaults to you", defaultValue = "---", customHandler = NullablePlayerHandler.class, descriptionKey = "adapt.command.help.target_player_defaults_to_you")
      PlayerRef player
  ) {
    CommandSource sender = CommandContext.source();
    if (level < 0 || level > MAXIMUM_LEVEL) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.LEVEL_RANGE)).send(sender);
      return;
    }
    PlayerRef targetPlayer = CommandSupport.targetPlayer(player, sender);
    if (targetPlayer == null) {
      return;
    }
    boolean all = skill.equals(CommandSupport.ALL);
    Skill<?> named = all ? null : CommandTargets.skill(skill.name(), sender);
    if (!all && named == null) {
      return;
    }
    CommandTargetExecutor.run(targetPlayer, () -> {
      EnginePlayerProfile profile = CommandSupport.readyProfile(targetPlayer, sender);
      if (profile == null) {
        return;
      }
      BulkResult result = new BulkResult("set skill");
      CommandSupport.eachLine(profile, CommandSupport.skillLines(profile, named), result,
          (EngineSkillProgress progress) -> progress.setLevel(level));
      result.report(sender, all
          ? AdaptLanguage.text(CommandRuntimeMessages.SET_SKILL_LEVELS, trusted("count", result.applied()),
          untrusted("player", targetPlayer.name()), trusted("level", level))
          : AdaptLanguage.text(CommandRuntimeMessages.SET_SKILL_LEVEL, untrusted("player", targetPlayer.name()),
          untrusted("skill", SkillHost.lineKey(named)), trusted("level", level)));
    }, sender);
  }

  @Director(description = "Set an adaptation level between 0 and 100 if the player can afford it.", descriptionKey = "adapt.command.help.set_an_adaptation_level_between_0_and_100_if_the_player_can_afford_it")
  public void adaptation(
      @Param(description = "Adaptation to set, by id such as herbalism/luck", descriptionKey = "adapt.command.help.adaptation_to_set_as_skill_adaptation")
      AdaptationListingHandler.AdaptationProvider adaptation,
      @Param(description = "Level between 0 and 100, clamped to the adaptation max", descriptionKey = "adapt.command.help.level_between_0_and_100_clamped_to_the_adaptation_max")
      int level,
      @Param(description = "Bypass power, knowledge, and permanence checks", defaultValue = "false", descriptionKey = "adapt.command.help.bypass_power_knowledge_and_permanence_checks")
      boolean force,
      @Param(description = "Target player, defaults to you", defaultValue = "---", customHandler = NullablePlayerHandler.class, descriptionKey = "adapt.command.help.target_player_defaults_to_you")
      PlayerRef player
  ) {
    CommandSource sender = CommandContext.source();
    if (level < 0 || level > MAXIMUM_LEVEL) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.LEVEL_RANGE)).send(sender);
      return;
    }
    PlayerRef targetPlayer = CommandSupport.targetPlayer(player, sender);
    if (targetPlayer == null) {
      return;
    }
    Adaptation<?> target = CommandTargets.adaptation(adaptation.name(), sender);
    if (target == null) {
      return;
    }
    CommandTargetExecutor.run(targetPlayer, () -> setAdaptation(target, level, force, targetPlayer, sender), sender);
  }

  private void setAdaptation(Adaptation<?> adaptation, int level, boolean force, PlayerRef targetPlayer, CommandSource sender) {
    EnginePlayerProfile profile = CommandSupport.readyProfile(targetPlayer, sender);
    if (profile == null) {
      return;
    }
    Skill<?> skill = adaptation.getSkill();
    SkillProgress progress = profile.skill(skill.getId());
    if (!progress.isAvailable()) {
      CommandTargetExecutor.send(sender, FConst.error(AdaptLanguage.text(
          CommandRuntimeMessages.SKILL_LINE_UNAVAILABLE, untrusted("skill", SkillHost.lineKey(skill)))));
      return;
    }

    Id id = adaptation.getId();
    int currentLevel = progress.adaptations().getOrDefault(id, 0);
    int targetLevel = Math.max(0, Math.min(level, adaptation.getMaxLevel()));
    if (targetLevel == currentLevel) {
      CommandTargetExecutor.send(sender, FConst.success(AdaptLanguage.text(
          CommandRuntimeMessages.ADAPTATION_ALREADY_LEVEL, untrusted("adaptation", id.toString()), trusted("level", currentLevel))));
      return;
    }

    LearnOptions options = (force ? LearnOptions.forced() : LearnOptions.paying()).quietly();
    boolean raising = targetLevel > currentLevel;
    LearnResult result = raising ? profile.learn(id, targetLevel, options) : profile.unlearn(id, targetLevel, options);
    if (result.succeeded()) {
      CommandTargetExecutor.send(sender, FConst.success(AdaptLanguage.text(CommandRuntimeMessages.SET_ADAPTATION_LEVEL,
          untrusted("player", targetPlayer.name()), untrusted("adaptation", id.toString()), trusted("level", targetLevel))));
      return;
    }
    int knowledgeCost = raising ? adaptation.getCostFor(targetLevel, currentLevel) : 0;
    int powerCost = raising ? Masteries.powerCost(profile.runtime().getData(), adaptation, targetLevel, currentLevel) : 0;
    CommandTargetExecutor.send(sender, FConst.error(refusal(result.status(), skill, adaptation, targetPlayer, profile,
        progress, targetLevel, knowledgeCost, powerCost)));
  }

  /** Why the player could not reach {@code targetLevel} of the adaptation. */
  private static String refusal(LearnResult.Status status, Skill<?> skill, Adaptation<?> adaptation, PlayerRef targetPlayer,
                                EnginePlayerProfile profile, SkillProgress progress, int targetLevel, int knowledgeCost,
                                int powerCost) {
    PlayerData data = profile.runtime().getData();
    String id = adaptation.getId().toString();
    return switch (status) {
      case REQUIREMENTS_MISSING -> AdaptLanguage.text(CommandRuntimeMessages.REQUIREMENTS_MISSING,
          untrusted("player", targetPlayer.name()),
          untrusted("requirements", AdaptationRequirements.describe(AdaptationRequirements.missing(adaptation, data))),
          untrusted("adaptation", id));
      case REQUIRED_BY_DEPENDENTS -> AdaptLanguage.text(CommandRuntimeMessages.REQUIRED_BY_DEPENDENTS,
          untrusted("adaptation", id),
          untrusted("dependents", AdaptationRequirements.names(AdaptationRequirements.dependents(adaptation, data, targetLevel))),
          untrusted("player", targetPlayer.name()));
      case INSUFFICIENT_POWER -> AdaptLanguage.text(CommandRuntimeMessages.POWER_INSUFFICIENT,
          trusted("needed", powerCost), trusted("available", profile.maxPower() - profile.power()));
      case INSUFFICIENT_KNOWLEDGE -> AdaptLanguage.text(CommandRuntimeMessages.KNOWLEDGE_INSUFFICIENT,
          untrusted("skill", SkillHost.lineKey(skill)), trusted("needed", knowledgeCost), trusted("available", progress.knowledge()));
      case INSUFFICIENT_FUNDS -> AdaptLanguage.text(CommandRuntimeMessages.VAULT_INSUFFICIENT_FUNDS);
      case ECONOMY_UNAVAILABLE, ECONOMY_FAILED -> AdaptLanguage.text(CommandRuntimeMessages.VAULT_TRANSACTION_FAILED);
      case PERMANENT -> AdaptLanguage.text(CommandRuntimeMessages.PERMANENT_ADAPTATION_LOWER, untrusted("adaptation", id));
      case CANCELLED -> AdaptLanguage.text(CommandRuntimeMessages.ADAPTATION_CHANGE_CANCELLED, untrusted("adaptation", id));
      default -> AdaptLanguage.text(CommandRuntimeMessages.NO_ADAPTATION_CHANGE, untrusted("adaptation", id),
          untrusted("player", targetPlayer.name()), trusted("level", progress.adaptations().getOrDefault(adaptation.getId(), 0)));
    };
  }
}
