package art.arcane.adapt.command;

import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.xp.XpAward;
import art.arcane.adapt.engine.player.EnginePlayerProfile;
import art.arcane.adapt.engine.player.EngineSkillProgress;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.CommandRuntimeMessages;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.util.command.FConst;
import art.arcane.adapt.util.director.context.AdaptationListingHandler;
import art.arcane.adapt.util.director.specialhandlers.NullablePlayerHandler;
import art.arcane.volmlib.util.director.DirectorOrigin;
import art.arcane.volmlib.util.director.annotations.Director;
import art.arcane.volmlib.util.director.annotations.Param;
import art.arcane.volmlib.util.localization.TextKey;

import java.util.function.Consumer;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;
import static art.arcane.volmlib.util.localization.MessageArgument.untrusted;

@CommandPermission("adapt.determine")
@Director(name = "add", origin = DirectorOrigin.BOTH, description = "Give a player XP or knowledge", descriptionKey = "adapt.command.help.add")
public class CommandAdd {
  private static final String XP_SOURCE = "command:adapt-add-xp";

  @Director(description = "Add XP to one or all of a player's skill lines", descriptionKey = "adapt.command.help.add_xp")
  public void xp(
      @Param(description = "A skill, or all", descriptionKey = "adapt.command.help.skill_or_all")
      AdaptationListingHandler.SkillOrAll skill,
      @Param(description = "XP to add, above 0", descriptionKey = "adapt.command.help.xp_amount")
      double amount,
      @Param(description = "Target player, defaults to you", defaultValue = "---", customHandler = NullablePlayerHandler.class, descriptionKey = "adapt.command.help.target_player_defaults_to_you")
      PlayerRef player
  ) {
    if (!Double.isFinite(amount) || amount <= 0D) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.AMOUNT_NOT_POSITIVE)).send(CommandContext.source());
      return;
    }
    XpAward award = XpAward.of(amount).from(XP_SOURCE);
    add("add xp", skill, player, (EngineSkillProgress progress) -> progress.award(award),
        CommandRuntimeMessages.ADDED_XP, CommandRuntimeMessages.ADDED_XP_ALL, amount);
  }

  @Director(description = "Add knowledge to one or all of a player's skill lines; a negative amount removes it", descriptionKey = "adapt.command.help.add_knowledge")
  public void knowledge(
      @Param(description = "A skill, or all", descriptionKey = "adapt.command.help.skill_or_all")
      AdaptationListingHandler.SkillOrAll skill,
      @Param(description = "Knowledge to add, not 0", descriptionKey = "adapt.command.help.knowledge_amount")
      long amount,
      @Param(description = "Target player, defaults to you", defaultValue = "---", customHandler = NullablePlayerHandler.class, descriptionKey = "adapt.command.help.target_player_defaults_to_you")
      PlayerRef player
  ) {
    if (amount == 0L) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.AMOUNT_ZERO)).send(CommandContext.source());
      return;
    }
    add("add knowledge", skill, player, (EngineSkillProgress progress) -> progress.addKnowledge(amount),
        CommandRuntimeMessages.ADDED_KNOWLEDGE, CommandRuntimeMessages.ADDED_KNOWLEDGE_ALL, amount);
  }

  private void add(String command, AdaptationListingHandler.SkillOrAll skill, PlayerRef player,
                   Consumer<EngineSkillProgress> change, TextKey one, TextKey every, Object amount) {
    CommandSource sender = CommandContext.source();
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
      BulkResult result = new BulkResult(command);
      CommandSupport.eachLine(profile, CommandSupport.skillLines(profile, named), result, change);
      result.report(sender, all
          ? AdaptLanguage.text(every, trusted("amount", amount), trusted("count", result.applied()),
          untrusted("player", targetPlayer.name()))
          : AdaptLanguage.text(one, trusted("amount", amount), untrusted("skill", SkillHost.lineKey(named)),
          untrusted("player", targetPlayer.name())));
    }, sender);
  }
}
