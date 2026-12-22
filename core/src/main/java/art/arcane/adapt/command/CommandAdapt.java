package art.arcane.adapt.command;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.item.GiveItem;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.api.player.MasterworkResult;
import art.arcane.adapt.api.player.MutationResult;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.client.server.AdaptScreens;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.engine.gui.MasterworkGui;
import art.arcane.adapt.engine.gui.MutationGui;
import art.arcane.adapt.engine.item.GiveCatalog;
import art.arcane.adapt.engine.masterwork.MasterworkMoment;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.player.EnginePlayerProfile;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.engine.preference.AestheticEffects;
import art.arcane.adapt.engine.preference.DarkMode;
import art.arcane.adapt.engine.preference.HudLines;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.engine.preference.PlayerSetting;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillMenus;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptDebugMode;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.LanguageSwitcherPort;
import art.arcane.adapt.localization.catalog.CommandRuntimeMessages;
import art.arcane.adapt.localization.catalog.SnippetsMessages;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.command.FConst;
import art.arcane.adapt.util.command.Feedback;
import art.arcane.adapt.util.director.context.AdaptationListingHandler;
import art.arcane.adapt.util.director.handlers.GiveItemHandler;
import art.arcane.adapt.util.director.handlers.HudLineHandler;
import art.arcane.adapt.util.director.handlers.PageToneHandler;
import art.arcane.adapt.util.director.specialhandlers.NullableOfflinePlayerHandler;
import art.arcane.adapt.util.director.specialhandlers.NullablePlayerHandler;
import art.arcane.volmlib.util.director.DirectorOrigin;
import art.arcane.volmlib.util.director.annotations.Director;
import art.arcane.volmlib.util.director.annotations.Param;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;
import static art.arcane.volmlib.util.localization.MessageArgument.untrusted;

@Director(name = "adapt", description = "Adapt skills, adaptations, and admin tools", descriptionKey = "adapt.command.help.adapt_skills_adaptations_and_admin_tools")
public class CommandAdapt {
  private static final String NO_SKILL = "---";
  private static final String MAIN = "main";
  private static final String GIVE_PERMISSION = "adapt.give";
  private static final String GLOBAL_BOOST_PERMISSION = "adapt.boost.global";
  static final String SKILL_KEY = "skill=";
  static final String PLAYER_KEY = "player=";

  static final double MINIMUM_XP_BOOST = -0.99D;
  static final double MAXIMUM_XP_BOOST = 999D;
  static final long MAXIMUM_XP_BOOST_SECONDS = Long.MAX_VALUE / 1000L;

  private final CommandReset resets = new CommandReset();
  private CommandSet set;
  private CommandAdd add;
  private CommandOrb orb;
  private CommandConfig config;
  private CommandClear clear;
  private CommandOrphans orphans;
  private CommandDebug debug;

  @Director(description = "Show the installed plugin version", descriptionKey = "adapt.command.help.version")
  @CommandPermission(AdaptCommands.ROOT_PERMISSION)
  public void version(@Param(name = "sender", contextual = true) CommandSource sender) {
    sender.sendMarkup(AdaptPorts.get(CommandHelpPort.class, CommandHelpPort.NONE)
        .version("Adapt", AdaptCore.platform().host().adaptVersion()));
  }

  @Director(description = "Choose your language or the server default")
  @CommandPermission("adapt.language.self")
  public void language() {
    AdaptPorts.get(LanguageSwitcherPort.class, LanguageSwitcherPort.NONE).command(CommandContext.source(), new String[0]);
  }

  static boolean isValidXpBoost(long seconds, double multiplier) {
    return seconds > 0L
        && seconds <= MAXIMUM_XP_BOOST_SECONDS
        && Double.isFinite(multiplier)
        && multiplier >= MINIMUM_XP_BOOST
        && multiplier <= MAXIMUM_XP_BOOST;
  }

  static long xpBoostDurationMillis(long seconds) {
    return Math.multiplyExact(seconds, 1000L);
  }

  @Director(description = "Boost a player's XP gain, or every player's with global=true", descriptionKey = "adapt.command.help.boost")
  @CommandPermission("adapt.boost")
  public void boost(
      @Param(description = "Positive duration in seconds", descriptionKey = "adapt.command.help.amount_of_seconds")
      long seconds,
      @Param(description = "Additive XP multiplier from -0.99 to 999", descriptionKey = "adapt.command.help.strength_of_the_boost")
      double multiplier,
      @Param(description = "Target player, defaults to you", defaultValue = "---", customHandler = NullablePlayerHandler.class, descriptionKey = "adapt.command.help.target_player_defaults_to_you")
      PlayerRef player,
      @Param(description = "Boost every player instead; needs adapt.boost.global", defaultValue = "false", descriptionKey = "adapt.command.help.boost_global")
      boolean global
  ) {
    CommandSource sender = CommandContext.source();
    if (global && !sender.hasPermission(GLOBAL_BOOST_PERMISSION)) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.MISSING_PERMISSION, trusted("permission", GLOBAL_BOOST_PERMISSION)))
          .send(sender);
      return;
    }
    if (global && player != null) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.GLOBAL_BOOST_WITH_PLAYER)).send(sender);
      return;
    }
    if (!isValidXpBoost(seconds, multiplier)) {
      FConst.error(AdaptLanguage.text(
          CommandRuntimeMessages.INVALID_XP_BOOST,
          trusted("seconds", MAXIMUM_XP_BOOST_SECONDS),
          trusted("minimum", MINIMUM_XP_BOOST),
          trusted("maximum", MAXIMUM_XP_BOOST)
      )).send(sender);
      return;
    }
    if (global) {
      PlayerApi.directory().boost(multiplier, xpBoostDurationMillis(seconds));
      FConst.success(boosted(seconds, multiplier)).send(sender);
      return;
    }
    PlayerRef targetPlayer = CommandSupport.targetPlayer(player, sender);
    if (targetPlayer == null) {
      return;
    }
    CommandTargetExecutor.run(targetPlayer, () -> {
      EnginePlayerProfile profile = CommandSupport.readyProfile(targetPlayer, sender);
      if (profile != null) {
        profile.boost(multiplier, xpBoostDurationMillis(seconds));
        CommandTargetExecutor.send(sender, FConst.success(boosted(seconds, multiplier)));
      }
    }, sender);
  }

  private static String boosted(long seconds, double multiplier) {
    return AdaptLanguage.text(CommandRuntimeMessages.BOOSTED_XP, trusted("multiplier", multiplier), trusted("seconds", seconds));
  }

  @Director(description = "Open the Adapt GUI", descriptionKey = "adapt.command.help.open_the_adapt_gui")
  @CommandPermission("adapt.gui")
  public void gui(
      @Param(description = "main, a skill or an adaptation", defaultValue = MAIN, descriptionKey = "adapt.command.help.gui_target")
      AdaptationListingHandler.AdaptationList target,
      @Param(description = "Target player, defaults to you", defaultValue = "---", customHandler = NullablePlayerHandler.class, descriptionKey = "adapt.command.help.target_player_defaults_to_you")
      PlayerRef player,
      @Param(description = "Bypass adapt.use permission checks when opening", defaultValue = "false", descriptionKey = "adapt.command.help.bypass_adapt_use_permission_checks_when_opening")
      boolean force
  ) {
    CommandSource sender = CommandContext.source();
    PlayerRef targetPlayer = CommandSupport.targetPlayer(player, sender);
    if (targetPlayer == null) {
      return;
    }
    if (target.equals(MAIN)) {
      CommandTargetExecutor.run(targetPlayer, () -> {
        if (CommandSupport.readyProfile(targetPlayer, sender) != null) {
          AdaptScreens.openSkills(targetPlayer);
        }
      }, sender);
      return;
    }
    Id id = CommandTargets.id(target.name());
    Skill<?> skill = CommandTargets.findSkill(id);
    Adaptation<?> adaptation = skill == null ? guiAdaptation(id) : null;
    if (skill == null && adaptation == null) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.UNKNOWN_GUI_TARGET,
          untrusted("target", CommandTargets.shown(target.name(), id)))).send(sender);
      return;
    }
    if (skill != null && !skill.isEnabled()) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.SKILL_DISABLED, untrusted("skill", SkillHost.lineKey(skill))))
          .send(sender);
      return;
    }
    if (adaptation != null && (!adaptation.isEnabled() || adaptation.getSkill() == null || !adaptation.getSkill().isEnabled())) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.ADAPTATION_DISABLED,
          untrusted("adaptation", adaptation.getId().toString()))).send(sender);
      return;
    }
    String shown = skill != null ? SkillHost.lineKey(skill) : adaptation.getId().toString();
    CommandTargetExecutor.run(targetPlayer, () -> {
      if (CommandSupport.readyProfile(targetPlayer, sender) == null) {
        return;
      }
      boolean opened = skill != null ? openSkillGui(skill, targetPlayer, force) : openAdaptationGui(adaptation, targetPlayer, force);
      CommandTargetExecutor.send(sender, opened
          ? FConst.success(AdaptLanguage.text(CommandRuntimeMessages.GUI_OPENED, untrusted("target", shown),
          untrusted("player", targetPlayer.name())))
          : FConst.error(AdaptLanguage.text(CommandRuntimeMessages.GUI_OPEN_DENIED, untrusted("target", shown),
          untrusted("player", targetPlayer.name()))));
    }, sender);
  }

  /** The adaptation of a registered skill with this id, or null; a GUI shows a skill's own adaptations only. */
  private static Adaptation<?> guiAdaptation(Id id) {
    if (id == null) {
      return null;
    }
    for (Skill<?> skill : CommandSupport.registry().getAllSkills()) {
      for (Adaptation<?> adaptation : skill.getAdaptations()) {
        if (adaptation.getId().equals(id)) {
          return adaptation;
        }
      }
    }
    return null;
  }

  static boolean openSkillGui(Skill<?> skill, PlayerRef player, boolean force) {
    return AdaptScreens.openSkill(player, skill, !force);
  }

  static boolean openAdaptationGui(Adaptation<?> adaptation, PlayerRef player, boolean force) {
    return AdaptScreens.openAdaptation(player, adaptation, !force);
  }

  @Director(name = "effects", origin = DirectorOrigin.PLAYER, description = "Turn the aesthetic effects of your abilities on or off", descriptionKey = "adapt.command.help.toggle_aesthetic_effects")
  @CommandPermission("adapt.effects")
  public void effects(
      @Param(description = "Explicit on/off state, omit to toggle", defaultValue = CommandSupport.TOGGLE, descriptionKey = "adapt.command.help.explicit_on_off_state_omit_to_toggle")
      String enabled
  ) {
    CommandSource sender = CommandContext.source();
    CommandSupport.Toggle toggle = CommandSupport.Toggle.parse(enabled);
    if (toggle == null) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.UNKNOWN_TOGGLE_STATE, untrusted("state", enabled))).send(sender);
      return;
    }
    EnginePlayerProfile profile = CommandSupport.readyProfile(CommandContext.player(), sender);
    if (profile == null) {
      return;
    }
    AdaptPlayer adaptPlayer = profile.runtime();
    boolean on = toggle.from(AestheticEffects.isOn(adaptPlayer.getData()));
    if (!AestheticEffects.set(adaptPlayer, on ? CommonPreferences.Toggle.ON : CommonPreferences.Toggle.OFF)) {
      FConst.error(AdaptLanguage.text(SnippetsMessages.EFFECTS_LOCKED)).send(sender);
      return;
    }
    FConst.success(AdaptLanguage.text(on ? SnippetsMessages.EFFECTS_ENABLED : SnippetsMessages.EFFECTS_DISABLED)).send(sender);
  }

  @Director(name = "theme", origin = DirectorOrigin.PLAYER, description = "Show the Adapt book on light or dark paper", descriptionKey = "adapt.command.help.theme")
  @CommandPermission("adapt.theme")
  public void theme(
      @Param(description = "light or dark, omit to switch", defaultValue = PageToneHandler.TOGGLE, customHandler = PageToneHandler.class, descriptionKey = "adapt.command.help.theme_tone")
      PageTone tone
  ) {
    CommandSource sender = CommandContext.source();
    EnginePlayerProfile profile = CommandSupport.readyProfile(CommandContext.player(), sender);
    if (profile == null) {
      return;
    }
    AdaptPlayer adaptPlayer = profile.runtime();
    PageTone target = tone != null ? tone
        : DarkMode.SETTING.resolve(adaptPlayer.getData()) == PageTone.DARK ? PageTone.LIGHT : PageTone.DARK;
    if (!DarkMode.SETTING.set(adaptPlayer, target)) {
      FConst.error(AdaptLanguage.text(SnippetsMessages.THEME_LOCKED)).send(sender);
      return;
    }
    FConst.success(AdaptLanguage.text(target == PageTone.DARK ? SnippetsMessages.THEME_DARK : SnippetsMessages.THEME_LIGHT)).send(sender);
  }

  @Director(name = "hud", origin = DirectorOrigin.PLAYER, description = "Show or hide your skill XP gains, level-up notices or pack HUD widgets", descriptionKey = "adapt.command.help.hud")
  @CommandPermission("adapt.hud")
  public void hud(
      @Param(description = "xp, level or widgets", customHandler = HudLineHandler.class, descriptionKey = "adapt.command.help.hud_line")
      HudLines.Line line,
      @Param(description = "Explicit on/off state, omit to toggle", defaultValue = CommandSupport.TOGGLE, descriptionKey = "adapt.command.help.explicit_on_off_state_omit_to_toggle")
      String enabled
  ) {
    CommandSource sender = CommandContext.source();
    CommandSupport.Toggle toggle = CommandSupport.Toggle.parse(enabled);
    if (toggle == null) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.UNKNOWN_TOGGLE_STATE, untrusted("state", enabled))).send(sender);
      return;
    }
    EnginePlayerProfile profile = CommandSupport.readyProfile(CommandContext.player(), sender);
    if (profile == null) {
      return;
    }
    AdaptPlayer adaptPlayer = profile.runtime();
    PlayerSetting<CommonPreferences.Toggle> setting = line.setting();
    boolean on = toggle.from(setting.resolve(adaptPlayer.getData()) == CommonPreferences.Toggle.ON);
    setting.set(adaptPlayer, on ? CommonPreferences.Toggle.ON : CommonPreferences.Toggle.OFF);
    String label = PlayerPreferences.shown(PlayerPreferences.label("", setting.preference()));
    FConst.success(AdaptLanguage.text(on ? SnippetsMessages.HUD_SHOWN : SnippetsMessages.HUD_HIDDEN, trusted("line", label))).send(sender);
  }

  @Director(name = "mutate", origin = DirectorOrigin.PLAYER, description = "Merge two of your skills into one mutated skill. This cannot be undone.", descriptionKey = "adapt.command.help.merge_two_of_your_skills")
  @CommandPermission(MutationGui.PERMISSION)
  public void mutate(
      @Param(description = "Skill that leads the mutation and names it", defaultValue = NO_SKILL, descriptionKey = "adapt.command.help.lead_skill")
      AdaptationListingHandler.SkillProvider lead,
      @Param(description = "Skill merged into the lead", defaultValue = NO_SKILL, descriptionKey = "adapt.command.help.partner_skill")
      AdaptationListingHandler.SkillProvider partner
  ) {
    CommandSource sender = CommandContext.source();
    PlayerRef player = CommandContext.player();
    CommandTargetExecutor.run(player, () -> mutateTarget(lead.name(), partner.name(), player, sender), sender);
  }

  private void mutateTarget(String leadName, String partnerName, PlayerRef player, CommandSource sender) {
    if (CommandSupport.readyProfile(player, sender) == null) {
      return;
    }
    if (NO_SKILL.equals(leadName)) {
      MutationGui.openLeads(player);
      return;
    }
    SkillRegistry registry = CommandSupport.registry();
    Skill<?> lead = registry.getSkill(leadName);
    Skill<?> partner = NO_SKILL.equals(partnerName) ? null : registry.getSkill(partnerName);
    if (lead != null && NO_SKILL.equals(partnerName)) {
      AdaptScreens.openMutation(player, lead);
      return;
    }
    if (lead == null || partner == null) {
      MutationResult.Status refused = (lead == null && knownElsewhere(registry, leadName))
          || (partner == null && knownElsewhere(registry, partnerName))
          ? MutationResult.Status.UNAVAILABLE_SKILL : MutationResult.Status.UNKNOWN_SKILL;
      CommandTargetExecutor.send(sender, FConst.error(MutationGui.resultText(refused, lead, partner)));
      return;
    }
    MutationGui.complete(player, lead, partner);
  }

  private static boolean knownElsewhere(SkillRegistry registry, String skill) {
    Id id = Id.tryParseAdapt(skill.toLowerCase(Locale.ROOT));
    return id != null && registry.getAnySkill(id) != null;
  }

  @Director(name = "unmutate", description = "Remove one or all of a player's skill mutations; both parent skills of each come back", descriptionKey = "adapt.command.help.remove_mutations")
  @CommandPermission(MutationGui.UNMUTATE_PERMISSION)
  public void unmutate(
      @Param(description = "The mutated skill, its lead or its partner, or all", descriptionKey = "adapt.command.help.mutation_or_all")
      String skill,
      @Param(description = "Target player, defaults to you", defaultValue = "---", customHandler = NullablePlayerHandler.class, descriptionKey = "adapt.command.help.target_player_defaults_to_you")
      PlayerRef player
  ) {
    CommandSource sender = CommandContext.source();
    PlayerRef targetPlayer = CommandSupport.targetPlayer(player, sender);
    if (targetPlayer == null) {
      return;
    }
    CommandTargetExecutor.run(targetPlayer, () -> {
      EnginePlayerProfile profile = CommandSupport.readyProfile(targetPlayer, sender);
      if (profile == null) {
        return;
      }
      if (CommandSupport.ALL.equalsIgnoreCase(skill.trim())) {
        unmutateAll(profile, targetPlayer, sender);
        return;
      }
      SkillPair mutation = SkillMutations.mutationNamed(profile.runtime().getData(), skill);
      MutationResult.Status result = mutation == null ? MutationResult.Status.NOT_MUTATED
          : profile.unmutate(mutation.lead()).status();
      if (result == MutationResult.Status.CANCELLED) {
        CommandTargetExecutor.send(sender, FConst.error(AdaptLanguage.text(CommandRuntimeMessages.MUTATION_CANCELLED)));
      } else if (result != MutationResult.Status.UNMUTATED) {
        CommandTargetExecutor.send(sender, FConst.error(AdaptLanguage.text(CommandRuntimeMessages.MUTATION_NOT_HELD,
            untrusted("player", targetPlayer.name()), untrusted("skill", skill))));
      } else {
        CommandTargetExecutor.send(sender, FConst.success(MutationGui.unmutatedText(mutation, targetPlayer.name())));
      }
    }, sender);
  }

  private static void unmutateAll(EnginePlayerProfile profile, PlayerRef targetPlayer, CommandSource sender) {
    BulkResult result = new BulkResult("unmutate all");
    for (SkillPair mutation : List.copyOf(profile.mutations())) {
      result.run(mutation.key(), () -> switch (profile.unmutate(mutation.lead()).status()) {
        case UNMUTATED -> null;
        case CANCELLED -> AdaptLanguage.text(CommandRuntimeMessages.REASON_CANCELLED);
        default -> AdaptLanguage.text(CommandRuntimeMessages.REASON_UNAVAILABLE);
      });
    }
    result.report(sender, AdaptLanguage.text(CommandRuntimeMessages.MUTATIONS_RESET,
        trusted("count", result.applied()), untrusted("player", targetPlayer.name())));
  }

  @Director(name = "masterwork", description = "Masterwork one of your skills at the mutation level. This cannot be undone.", descriptionKey = "adapt.command.help.masterwork")
  @CommandPermission(MasterworkGui.PERMISSION)
  public void masterwork(
      @Param(description = "Skill to masterwork; none lists your skills", defaultValue = NO_SKILL, descriptionKey = "adapt.command.help.masterwork_skill")
      AdaptationListingHandler.SkillProvider skill,
      @Param(description = "Target player, defaults to you", defaultValue = "---", customHandler = NullablePlayerHandler.class, descriptionKey = "adapt.command.help.target_player_defaults_to_you")
      PlayerRef player
  ) {
    CommandSource sender = CommandContext.source();
    PlayerRef targetPlayer = CommandSupport.targetPlayer(player, sender);
    if (targetPlayer == null) {
      return;
    }
    boolean self = sender.player().map((PlayerRef own) -> own.uuid().equals(targetPlayer.uuid())).orElse(false);
    if (!self && !sender.hasPermission(MasterworkGui.RESET_PERMISSION)) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.MISSING_PERMISSION,
          trusted("permission", MasterworkGui.RESET_PERMISSION))).send(sender);
      return;
    }
    CommandTargetExecutor.run(targetPlayer, () -> {
      EnginePlayerProfile profile = CommandSupport.readyProfile(targetPlayer, sender);
      if (profile == null) {
        return;
      }
      SkillRegistry registry = CommandSupport.registry();
      if (NO_SKILL.equals(skill.name())) {
        CommandTargetExecutor.send(sender, Feedback.builder()
            .messages(MasterworkGui.listLines(masterworkSkills(registry, targetPlayer), profile.runtime().getData())).build());
        return;
      }
      Skill<?> found = registry.getSkill(skill.name());
      MasterworkResult.Status status = found == null
          ? knownElsewhere(registry, skill.name()) ? MasterworkResult.Status.UNAVAILABLE_SKILL : MasterworkResult.Status.UNKNOWN_SKILL
          : profile.masterwork(found.getId()).status();
      if (status == MasterworkResult.Status.MASTERWORKED && self) {
        return;
      }
      String text = MasterworkGui.resultText(status, found == null ? skill.name() : found.getLocalizedName(), targetPlayer.name());
      CommandTargetExecutor.send(sender, status == MasterworkResult.Status.MASTERWORKED ? FConst.success(text) : FConst.error(text));
    }, sender);
  }

  /** The base skills {@code player} may use, by name, as {@code /adapt masterwork} lists them. */
  static List<Skill<?>> masterworkSkills(SkillRegistry registry, PlayerRef player) {
    List<Skill<?>> skills = new ArrayList<>();
    for (Skill<?> registered : registry.getSkills()) {
      if (registered != null && registered.isEnabled() && registered.hasUsePermission(player)) {
        skills.add(registered);
      }
    }
    skills.sort(Comparator.comparing((Skill<?> listed) -> SkillMenus.sortKey(listed.getDisplayName())));
    return skills;
  }

  /** {@code /adapt masterwork preview <skill>}, which {@link AdaptCommands} routes here. */
  @Director(name = AdaptCommands.MASTERWORK_PREVIEW, hidden = true, description = "Play a skill's masterwork ceremony without masterworking it", descriptionKey = "adapt.command.help.masterwork_preview")
  @CommandPermission(MasterworkGui.RESET_PERMISSION)
  public void masterworkPreview(
      @Param(description = "Skill whose ceremony plays", descriptionKey = "adapt.command.help.masterwork_skill")
      AdaptationListingHandler.SkillProvider skill,
      @Param(description = "Target player, defaults to you", defaultValue = "---", customHandler = NullablePlayerHandler.class, descriptionKey = "adapt.command.help.target_player_defaults_to_you")
      PlayerRef player
  ) {
    CommandSource sender = CommandContext.source();
    PlayerRef targetPlayer = CommandSupport.targetPlayer(player, sender);
    if (targetPlayer == null) {
      return;
    }
    CommandTargetExecutor.run(targetPlayer, () -> {
      SkillRegistry registry = CommandSupport.registry();
      Skill<?> found = registry.getSkill(skill.name());
      if (found == null) {
        CommandTargetExecutor.send(sender, FConst.error(MasterworkGui.resultText(knownElsewhere(registry, skill.name())
            ? MasterworkResult.Status.UNAVAILABLE_SKILL : MasterworkResult.Status.UNKNOWN_SKILL, skill.name(), targetPlayer.name())));
        return;
      }
      MasterworkMoment.celebrate(targetPlayer, found, true);
      CommandTargetExecutor.send(sender, FConst.success(AdaptLanguage.text(CommandRuntimeMessages.MASTERWORK_PREVIEWED,
          untrusted("skill", found.getLocalizedName()), untrusted("player", targetPlayer.name()))));
    }, sender);
  }

  @Director(name = "unmasterwork", description = "Remove one or all of a player's masterworks", descriptionKey = "adapt.command.help.remove_masterworks")
  @CommandPermission(MasterworkGui.PERMISSION)
  @DebugModeCommand
  public void unmasterwork(
      @Param(description = "A masterworked skill, or all", descriptionKey = "adapt.command.help.masterwork_or_all")
      String skill,
      @Param(description = "Target player, defaults to you", defaultValue = "---", customHandler = NullablePlayerHandler.class, descriptionKey = "adapt.command.help.target_player_defaults_to_you")
      PlayerRef player
  ) {
    CommandSource sender = CommandContext.source();
    if (sender.player().map((PlayerRef own) -> !AdaptDebugMode.isActive(own)).orElse(false)) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.MASTERWORK_DEBUG_ONLY)).send(sender);
      return;
    }
    PlayerRef targetPlayer = CommandSupport.targetPlayer(player, sender);
    if (targetPlayer == null) {
      return;
    }
    boolean self = sender.player().map((PlayerRef own) -> own.uuid().equals(targetPlayer.uuid())).orElse(false);
    if (!self && !sender.hasPermission(MasterworkGui.RESET_PERMISSION)) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.MISSING_PERMISSION,
          trusted("permission", MasterworkGui.RESET_PERMISSION))).send(sender);
      return;
    }
    CommandTargetExecutor.run(targetPlayer, () -> {
      EnginePlayerProfile profile = CommandSupport.readyProfile(targetPlayer, sender);
      if (profile == null) {
        return;
      }
      if (CommandSupport.ALL.equalsIgnoreCase(skill.trim())) {
        unmasterworkAll(profile, targetPlayer, sender);
        return;
      }
      Id masterwork = SkillMasterworks.masterworkNamed(profile.runtime().getData(), skill);
      MasterworkResult.Status status = masterwork == null ? MasterworkResult.Status.NOT_MASTERWORKED
          : profile.unmasterwork(masterwork).status();
      Skill<?> named = masterwork == null ? null : CommandSupport.registry().getSkill(masterwork);
      String text = MasterworkGui.resultText(status, named == null ? skill : named.getLocalizedName(), targetPlayer.name());
      CommandTargetExecutor.send(sender, status == MasterworkResult.Status.UNMASTERWORKED ? FConst.success(text) : FConst.error(text));
    }, sender);
  }

  private static void unmasterworkAll(EnginePlayerProfile profile, PlayerRef targetPlayer, CommandSource sender) {
    BulkResult result = new BulkResult("unmasterwork all");
    for (Id skill : profile.masterworks()) {
      result.run(skill.toString(), () -> switch (profile.unmasterwork(skill).status()) {
        case UNMASTERWORKED -> null;
        case CANCELLED -> AdaptLanguage.text(CommandRuntimeMessages.REASON_CANCELLED);
        default -> AdaptLanguage.text(CommandRuntimeMessages.REASON_UNAVAILABLE);
      });
    }
    result.report(sender, AdaptLanguage.text(CommandRuntimeMessages.MASTERWORKS_RESET,
        trusted("count", result.applied()), untrusted("player", targetPlayer.name())));
  }

  /**
   * What the skill argument of {@code /adapt unmasterwork} can name, starting with what {@code args} ends with: all,
   * then the masterworked skills of the player a {@code player=} argument names, or of the sender. Empty for a
   * player outside debug mode.
   */
  static List<String> masterworkSuggestions(CommandSource source, String[] args) {
    AdaptCore core = AdaptCore.current();
    AdaptServer server = core == null ? null : core.getAdaptServer();
    if (server == null || source.player().map((PlayerRef own) -> !AdaptDebugMode.isActive(own)).orElse(false)) {
      return List.of();
    }
    PlayerRef target = source.player().orElse(null);
    for (int i = 1; i < args.length - 1; i++) {
      if (args[i].regionMatches(true, 0, PLAYER_KEY, 0, PLAYER_KEY.length())) {
        target = online(server, args[i].substring(PLAYER_KEY.length()));
      }
    }
    String typed = args[args.length - 1];
    String key = typed.regionMatches(true, 0, SKILL_KEY, 0, SKILL_KEY.length()) ? SKILL_KEY : "";
    String prefix = typed.substring(key.length()).toLowerCase(Locale.ROOT);
    List<String> options = new ArrayList<>(List.of(CommandSupport.ALL));
    AdaptPlayer adaptPlayer = target == null ? null : server.getOnlineAdaptPlayer(target.uuid());
    if (adaptPlayer != null) {
      for (Id skill : adaptPlayer.getData().getMasterworks()) {
        options.add(skill.toString());
      }
    }
    List<String> suggestions = new ArrayList<>();
    for (String option : options) {
      if (option.startsWith(prefix)) {
        suggestions.add(key + option);
      }
    }
    return suggestions;
  }

  /**
   * What the skill argument of {@code /adapt unmutate} can name, starting with what {@code args} ends with: all, then
   * the mutated skills of the player a {@code player=} argument names, or of the sender, and the skills in them. Empty
   * without the permission.
   */
  static List<String> mutationSuggestions(CommandSource source, String[] args) {
    AdaptCore core = AdaptCore.current();
    AdaptServer server = core == null ? null : core.getAdaptServer();
    if (server == null || !source.hasPermission(MutationGui.UNMUTATE_PERMISSION)) {
      return List.of();
    }
    PlayerRef target = source.player().orElse(null);
    for (int i = 1; i < args.length - 1; i++) {
      if (args[i].regionMatches(true, 0, PLAYER_KEY, 0, PLAYER_KEY.length())) {
        target = online(server, args[i].substring(PLAYER_KEY.length()));
      }
    }
    String typed = args[args.length - 1];
    String key = typed.regionMatches(true, 0, SKILL_KEY, 0, SKILL_KEY.length()) ? SKILL_KEY : "";
    String prefix = typed.substring(key.length()).toLowerCase(Locale.ROOT);
    List<String> options = new ArrayList<>(List.of(CommandSupport.ALL));
    AdaptPlayer adaptPlayer = target == null ? null : server.getOnlineAdaptPlayer(target.uuid());
    if (adaptPlayer != null) {
      for (SkillPair mutation : adaptPlayer.getData().getMutations()) {
        options.addAll(List.of(mutation.key(), mutation.lead().toString(), mutation.partner().toString()));
      }
    }
    List<String> suggestions = new ArrayList<>();
    for (String option : options) {
      if (option.startsWith(prefix)) {
        suggestions.add(key + option);
      }
    }
    return suggestions;
  }

  private static PlayerRef online(AdaptServer server, String name) {
    for (PlayerRef online : server.getOnlinePlayerSnapshot()) {
      if (online.name().equalsIgnoreCase(name)) {
        return online;
      }
    }
    return null;
  }

  @Director(description = "Give Adapt items to yourself or a target player", descriptionKey = "adapt.command.help.give_adapt_items_to_yourself_or_a_target_player")
  @CommandPermission(GIVE_PERMISSION)
  public void give(
      @Param(description = "Item id, a category such as golemancy, or all", descriptionKey = "adapt.command.help.item_id_a_category_such_as_golemancy_or_all")
      GiveItemHandler.Selection item,
      @Param(description = "Amount of each item, defaults to 1", defaultValue = "1", descriptionKey = "adapt.command.help.amount_of_each_item_defaults_to_1")
      int amount,
      @Param(description = "Target player, defaults to you", defaultValue = "---", customHandler = NullablePlayerHandler.class, descriptionKey = "adapt.command.help.target_player_defaults_to_you")
      PlayerRef player
  ) {
    CommandSource sender = CommandContext.source();
    List<GiveItem> chosen = GiveCatalog.select(GiveCatalog.items(CommandSupport.registry()), item.name());
    if (chosen.isEmpty()) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.GIVE_UNKNOWN_ITEM, untrusted("item", item.name()))).send(sender);
      return;
    }
    PlayerRef targetPlayer = CommandSupport.targetPlayer(player, sender);
    if (targetPlayer == null) {
      return;
    }
    CommandTargetExecutor.run(targetPlayer, () -> giveItems(chosen, amount, targetPlayer, sender), sender);
  }

  private static void giveItems(List<GiveItem> chosen, int amount, PlayerRef targetPlayer, CommandSource sender) {
    BulkResult result = new BulkResult("give");
    AtomicInteger dropped = new AtomicInteger();
    for (GiveItem giveItem : chosen) {
      result.count(GiveCatalog.name(giveItem.id()), () -> {
        int given = 0;
        for (ItemRef stack : GiveCatalog.stacks(giveItem, amount)) {
          given += stack.amount();
          for (ItemRef leftover : targetPlayer.inventory().addItem(stack)) {
            targetPlayer.world().dropItemNaturally(targetPlayer.location().position(), leftover);
            dropped.addAndGet(leftover.amount());
          }
        }
        return given;
      });
    }
    result.report(sender, chosen.size() == 1
        ? AdaptLanguage.text(CommandRuntimeMessages.GIVEN, trusted("amount", result.applied()),
        untrusted("item", GiveCatalog.name(chosen.getFirst().id())), untrusted("player", targetPlayer.name()))
        : AdaptLanguage.text(CommandRuntimeMessages.GIVEN_MANY, untrusted("player", targetPlayer.name()),
        trusted("count", result.applied())));
    if (dropped.get() > 0) {
      CommandTargetExecutor.send(sender, FConst.info(AdaptLanguage.text(CommandRuntimeMessages.GIVE_DROPPED,
          untrusted("player", targetPlayer.name()), trusted("count", dropped.get()))));
    }
  }

  @Director(name = "pack", origin = DirectorOrigin.PLAYER, description = "Send the Adapt pack again", descriptionKey = "adapt.command.help.send_the_adapt_pack_again")
  @CommandPermission(CommandPack.PERMISSION)
  public void pack() {
    CommandPack.offer(CommandContext.source(), CommandContext.player());
  }

  @Director(name = "reset", description = "Permanently delete all Adapt data for a player", descriptionKey = "adapt.command.help.permanently_delete_all_adapt_data_for_a_player")
  @CommandPermission("adapt.clear")
  public void reset(
      @Param(description = "Target player, defaults to you", defaultValue = "---", customHandler = NullableOfflinePlayerHandler.class, descriptionKey = "adapt.command.help.target_player_defaults_to_you")
      KnownPlayer player
  ) {
    resets.confirm(CommandContext.source(), player);
  }
}
