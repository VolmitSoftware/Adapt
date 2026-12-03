package art.arcane.adapt.command;

import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.CommandRuntimeMessages;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.util.command.FConst;
import art.arcane.adapt.util.director.specialhandlers.NullablePlayerHandler;
import art.arcane.volmlib.util.director.DirectorOrigin;
import art.arcane.volmlib.util.director.annotations.Director;
import art.arcane.volmlib.util.director.annotations.Param;
import art.arcane.volmlib.util.localization.TextKey;

import java.util.function.Consumer;

import static art.arcane.volmlib.util.localization.MessageArgument.untrusted;

@CommandPermission("adapt.clear")
@Director(name = "clear", origin = DirectorOrigin.BOTH, description = "Clear player progression data", descriptionKey = "adapt.command.help.clear_player_progression_data")
public class CommandClear {

  @Director(description = "Clear all player data (XP, knowledge, adaptations, stats, discoveries, advancements, wisdom)", descriptionKey = "adapt.command.help.clear_all_player_data_xp_knowledge_adaptations_stats_discoveries_advancements_wisdom")
  public void all(
      @Param(description = "Target player, defaults to you", defaultValue = "---", customHandler = NullablePlayerHandler.class, descriptionKey = "adapt.command.help.target_player_defaults_to_you")
      PlayerRef player
  ) {
    clear(player, PlayerProfile::reset, CommandRuntimeMessages.CLEARED_ALL);
  }

  @Director(description = "Clear XP across all skill lines", descriptionKey = "adapt.command.help.clear_xp_across_all_skill_lines")
  public void xp(
      @Param(description = "Target player, defaults to you", defaultValue = "---", customHandler = NullablePlayerHandler.class, descriptionKey = "adapt.command.help.target_player_defaults_to_you")
      PlayerRef player
  ) {
    clear(player, PlayerProfile::clearXp, CommandRuntimeMessages.CLEARED_XP);
  }

  @Director(description = "Clear knowledge across all skill lines", descriptionKey = "adapt.command.help.clear_knowledge_across_all_skill_lines")
  public void knowledge(
      @Param(description = "Target player, defaults to you", defaultValue = "---", customHandler = NullablePlayerHandler.class, descriptionKey = "adapt.command.help.target_player_defaults_to_you")
      PlayerRef player
  ) {
    clear(player, PlayerProfile::clearKnowledge, CommandRuntimeMessages.CLEARED_KNOWLEDGE);
  }

  @Director(description = "Unlearn all adaptations across all skill lines", descriptionKey = "adapt.command.help.unlearn_all_adaptations_across_all_skill_lines")
  public void adaptations(
      @Param(description = "Target player, defaults to you", defaultValue = "---", customHandler = NullablePlayerHandler.class, descriptionKey = "adapt.command.help.target_player_defaults_to_you")
      PlayerRef player
  ) {
    clear(player, PlayerProfile::clearAdaptations, CommandRuntimeMessages.CLEARED_ADAPTATIONS);
  }

  @Director(description = "Clear the stats map", descriptionKey = "adapt.command.help.clear_the_stats_map")
  public void stats(
      @Param(description = "Target player, defaults to you", defaultValue = "---", customHandler = NullablePlayerHandler.class, descriptionKey = "adapt.command.help.target_player_defaults_to_you")
      PlayerRef player
  ) {
    clear(player, PlayerProfile::clearStats, CommandRuntimeMessages.CLEARED_STATS);
  }

  @Director(description = "Clear all discovery data (biomes, mobs, foods, items, recipes, etc.)", descriptionKey = "adapt.command.help.clear_all_discovery_data_biomes_mobs_foods_items_recipes_etc")
  public void discoveries(
      @Param(description = "Target player, defaults to you", defaultValue = "---", customHandler = NullablePlayerHandler.class, descriptionKey = "adapt.command.help.target_player_defaults_to_you")
      PlayerRef player
  ) {
    clear(player, PlayerProfile::clearDiscoveries, CommandRuntimeMessages.CLEARED_DISCOVERIES);
  }

  private static void clear(PlayerRef player, Consumer<PlayerProfile> clearing, TextKey cleared) {
    CommandSource sender = CommandContext.source();
    PlayerRef targetPlayer = CommandSupport.targetPlayer(player, sender);
    if (targetPlayer == null) {
      return;
    }
    CommandTargetExecutor.run(targetPlayer, () -> {
      PlayerProfile profile = CommandSupport.readyProfile(targetPlayer, sender);
      if (profile != null) {
        clearing.accept(profile);
        CommandTargetExecutor.send(sender, FConst.success(AdaptLanguage.text(cleared, untrusted("player", targetPlayer.name()))));
      }
    }, sender);
  }
}
