package art.arcane.adapt.command;

import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.engine.item.ExperienceOrb;
import art.arcane.adapt.engine.item.KnowledgeOrb;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.CommandRuntimeMessages;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.command.FConst;
import art.arcane.adapt.util.director.context.AdaptationListingHandler;
import art.arcane.adapt.util.director.specialhandlers.NullablePlayerHandler;
import art.arcane.volmlib.util.director.DirectorOrigin;
import art.arcane.volmlib.util.director.annotations.Director;
import art.arcane.volmlib.util.director.annotations.Param;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;
import static art.arcane.volmlib.util.localization.MessageArgument.untrusted;

@CommandPermission("adapt.cheatitem")
@Director(name = "orb", origin = DirectorOrigin.BOTH, description = "Give experience or knowledge orbs", descriptionKey = "adapt.command.help.orb")
public class CommandOrb {
  private static final String RANDOM = "random";

  @Director(description = "Give an experience orb to yourself or a target player", descriptionKey = "adapt.command.help.give_an_experience_orb_to_yourself_or_a_target_player")
  public void xp(
      @Param(description = "Skill name, or all / random", descriptionKey = "adapt.command.help.skill_name_or_all_random")
      AdaptationListingHandler.AdaptationSkillList skill,
      @Param(description = "Experience per orb", defaultValue = "10", descriptionKey = "adapt.command.help.experience_per_orb")
      int amount,
      @Param(description = "Target player, defaults to you", defaultValue = "---", customHandler = NullablePlayerHandler.class, descriptionKey = "adapt.command.help.target_player_defaults_to_you")
      PlayerRef player
  ) {
    give(skill, amount, player, (Map<String, Integer> skills) -> {
      Map<String, Double> experience = new LinkedHashMap<>();
      skills.forEach((String key, Integer each) -> experience.put(key, each.doubleValue()));
      return ExperienceOrb.with(experience);
    });
  }

  @Director(description = "Give a knowledge orb to yourself or a target player", descriptionKey = "adapt.command.help.give_a_knowledge_orb_to_yourself_or_a_target_player")
  public void knowledge(
      @Param(description = "Skill name, or all / random", descriptionKey = "adapt.command.help.skill_name_or_all_random")
      AdaptationListingHandler.AdaptationSkillList skill,
      @Param(description = "Knowledge per orb", defaultValue = "10", descriptionKey = "adapt.command.help.knowledge_per_orb")
      int amount,
      @Param(description = "Target player, defaults to you", defaultValue = "---", customHandler = NullablePlayerHandler.class, descriptionKey = "adapt.command.help.target_player_defaults_to_you")
      PlayerRef player
  ) {
    give(skill, amount, player, KnowledgeOrb::with);
  }

  /** Gives one orb holding {@code amount} for each skill the argument names; {@code orb} makes it from skill keys. */
  private void give(AdaptationListingHandler.AdaptationSkillList skill, int amount, PlayerRef player,
                    Function<Map<String, Integer>, ItemRef> orb) {
    CommandSource sender = CommandContext.source();
    if (amount <= 0) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.AMOUNT_NOT_POSITIVE)).send(sender);
      return;
    }
    PlayerRef targetPlayer = CommandSupport.targetPlayer(player, sender);
    if (targetPlayer == null) {
      return;
    }
    if (skill.equals(CommandSupport.ALL)) {
      CommandTargetExecutor.run(targetPlayer, () -> giveAll(amount, targetPlayer, sender, orb), sender);
      return;
    }
    SkillRegistry registry = CommandSupport.registry();
    if (skill.equals(RANDOM)) {
      List<Skill<?>> enabled = registry.getSkills();
      if (enabled.isEmpty()) {
        FConst.error(AdaptLanguage.text(CommandRuntimeMessages.NO_SKILLS_REGISTERED)).send(sender);
        return;
      }
      String key = SkillHost.lineKey(enabled.get(ThreadLocalRandom.current().nextInt(enabled.size())));
      deliver(targetPlayer, orb, Map.of(key, amount), sender, AdaptLanguage.text(CommandRuntimeMessages.GIVING_RANDOM_ORB));
      return;
    }
    Id id = CommandTargets.id(skill.name());
    Skill<?> found = CommandTargets.findSkill(id);
    if (found == null) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.UNKNOWN_SKILL_ORB, untrusted("skill", CommandTargets.shown(skill.name(), id))))
          .send(sender);
      return;
    }
    String key = SkillHost.lineKey(found);
    if (registry.getSkill(key) == null) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.SKILL_DISABLED, untrusted("skill", key))).send(sender);
      return;
    }
    deliver(targetPlayer, orb, Map.of(key, amount), sender,
        AdaptLanguage.text(CommandRuntimeMessages.GIVING_SKILL_ORB, untrusted("skill", key)));
  }

  /** One orb holding every enabled skill; each skill the registry does not resolve is named as skipped. */
  private static void giveAll(int amount, PlayerRef targetPlayer, CommandSource sender,
                              Function<Map<String, Integer>, ItemRef> orb) {
    SkillRegistry registry = CommandSupport.registry();
    BulkResult result = new BulkResult("orb all");
    Map<String, Integer> skills = new LinkedHashMap<>();
    for (Skill<?> skill : registry.getAllSkills()) {
      String key = SkillHost.lineKey(skill);
      result.run(key, () -> {
        if (registry.getSkill(key) == null) {
          return AdaptLanguage.text(CommandRuntimeMessages.REASON_DISABLED);
        }
        skills.put(key, amount);
        return null;
      });
    }
    if (!skills.isEmpty()) {
      targetPlayer.inventory().addItem(orb.apply(skills));
    }
    result.report(sender, AdaptLanguage.text(CommandRuntimeMessages.GIVING_ORBS, trusted("count", result.applied())));
  }

  private static void deliver(PlayerRef targetPlayer, Function<Map<String, Integer>, ItemRef> orb,
                              Map<String, Integer> skills, CommandSource sender, String given) {
    CommandTargetExecutor.run(targetPlayer, () -> {
      targetPlayer.inventory().addItem(orb.apply(skills));
      CommandTargetExecutor.send(sender, FConst.success(given));
    }, sender);
  }
}
