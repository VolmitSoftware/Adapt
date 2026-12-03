package art.arcane.adapt.command;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptEnvironment;
import art.arcane.adapt.AdaptLog;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.engine.gui.ConfigGui;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.CommandRuntimeMessages;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.command.FConst;
import art.arcane.adapt.util.director.context.AdaptationListingHandler;
import art.arcane.volmlib.util.director.DirectorOrigin;
import art.arcane.volmlib.util.director.annotations.Director;
import art.arcane.volmlib.util.director.annotations.Param;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.Date;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;
import static art.arcane.volmlib.util.localization.MessageArgument.untrusted;

@CommandPermission("adapt.configurator")
@Director(name = "config", origin = DirectorOrigin.BOTH, description = "Edit, reload and reset the Adapt configs", descriptionKey = "adapt.command.help.config")
public class CommandConfig {
  private static final String MAIN_CONFIG = "adapt.toml";

  @Director(origin = DirectorOrigin.PLAYER, description = "Open the in-game Adapt config editor", descriptionKey = "adapt.command.help.open_the_in_game_adapt_config_editor")
  public void edit() {
    ConfigGui.open(CommandContext.player());
  }

  @Director(description = "Apply config files edited on disk", descriptionKey = "adapt.command.help.apply_config_files_edited_on_disk")
  public void reload() {
    CommandSource sender = CommandContext.source();
    AdaptCore.get().getHotload().reload().whenComplete((Integer applied, Throwable failure) -> {
      if (failure != null) {
        CommandTargetExecutor.send(sender, FConst.error(AdaptLanguage.text(
            CommandRuntimeMessages.CONFIG_RELOAD_FAILED, untrusted("reason", String.valueOf(failure.getMessage())))));
        return;
      }
      CommandTargetExecutor.send(sender, FConst.success(AdaptLanguage.text(
          CommandRuntimeMessages.CONFIG_RELOADED, trusted("count", applied))));
    });
  }

  @Director(description = "Reset a skill, an adaptation or every config to defaults; all archives the old files first", descriptionKey = "adapt.command.help.config_reset")
  public void reset(
      @Param(description = "A skill id, an adaptation id, or all", descriptionKey = "adapt.command.help.config_reset_target")
      AdaptationListingHandler.ConfigTarget target
  ) {
    CommandSource sender = CommandContext.source();
    if (target.equals(CommandSupport.ALL)) {
      resetAll(sender);
      return;
    }
    Id id = CommandTargets.id(target.name());
    Skill<?> skill = CommandTargets.findSkill(id);
    if (skill != null) {
      resetSkill(skill, sender);
      return;
    }
    Adaptation<?> adaptation = CommandTargets.findAdaptation(id);
    if (adaptation != null) {
      resetAdaptation(adaptation, sender);
      return;
    }
    FConst.error(AdaptLanguage.text(CommandRuntimeMessages.UNKNOWN_CONFIG_TARGET,
        untrusted("target", CommandTargets.shown(target.name(), id)))).send(sender);
  }

  private static void resetSkill(Skill<?> skill, CommandSource sender) {
    String key = SkillHost.lineKey(skill);
    if (!(skill instanceof SimpleSkill<?> simpleSkill)) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.SKILL_RESET_UNSUPPORTED, untrusted("skill", key))).send(sender);
      return;
    }
    if (!ComponentHost.of(simpleSkill).writeDefaultConfig() || !CommandSupport.registry().hotReloadSkillConfig(skill.getId())) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.DEFAULT_CONFIG_RELOAD_FAILED, untrusted("target", key))).send(sender);
      return;
    }
    FConst.success(AdaptLanguage.text(CommandRuntimeMessages.SKILL_RESET, untrusted("skill", key))).send(sender);
  }

  private static void resetAdaptation(Adaptation<?> adaptation, CommandSource sender) {
    String id = adaptation.getId().toString();
    if (!(adaptation instanceof SimpleAdaptation<?> simpleAdaptation)) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.ADAPTATION_RESET_UNSUPPORTED, untrusted("adaptation", id))).send(sender);
      return;
    }
    if (!ComponentHost.of(simpleAdaptation).writeDefaultConfig()
        || !CommandSupport.registry().hotReloadAdaptationConfig(adaptation.getId())) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.DEFAULT_CONFIG_RELOAD_FAILED, untrusted("target", id))).send(sender);
      return;
    }
    FConst.success(AdaptLanguage.text(CommandRuntimeMessages.ADAPTATION_RESET, untrusted("adaptation", id))).send(sender);
  }

  /** Archives every config file, then writes each default in place: a reload keeps the live config of a missing file. */
  private static void resetAll(CommandSource sender) {
    String timestamp = new SimpleDateFormat("yyyy-MM-dd_HHmmss").format(new Date());
    File archiveDir = dataFolder("config-archive", timestamp);
    int archived = 0;
    File mainConfig = AdaptEnvironment.dataFile(MAIN_CONFIG);
    if (mainConfig.exists() && archiveFile(mainConfig, new File(archiveDir, MAIN_CONFIG))) {
      archived++;
    }
    archived += archiveFolder(dataFolder("skills"), new File(archiveDir, "skills"));
    archived += archiveFolder(dataFolder("adaptations"), new File(archiveDir, "adaptations"));
    FConst.success(AdaptLanguage.text(CommandRuntimeMessages.CONFIGS_ARCHIVED, trusted("count", archived),
        trusted("timestamp", timestamp))).send(sender);

    BulkResult result = new BulkResult("config reset all");
    result.count(MAIN_CONFIG, () -> written(AdaptConfig.resetToDefaults(), MAIN_CONFIG, result));
    SkillRegistry registry = CommandSupport.registry();
    for (Skill<?> skill : registry.getAllSkills()) {
      result.count(SkillHost.lineKey(skill), () -> resetSkillDefaults(skill, registry, result));
    }
    result.report(sender, AdaptLanguage.text(CommandRuntimeMessages.CONFIGS_RESET, trusted("count", result.applied())));
  }

  /** Writes the defaults of a skill and its adaptations; the number written counts once the skill reloads. */
  private static int resetSkillDefaults(Skill<?> skill, SkillRegistry registry, BulkResult result) {
    int written = 0;
    if (skill instanceof SimpleSkill<?> simpleSkill) {
      written += written(ComponentHost.of(simpleSkill).writeDefaultConfig(), SkillHost.lineKey(skill), result);
    }
    for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(skill)) {
      if (adaptation instanceof SimpleAdaptation<?> simpleAdaptation) {
        written += written(ComponentHost.of(simpleAdaptation).writeDefaultConfig(), adaptation.getId().toString(), result);
      }
    }
    if (!registry.hotReloadSkillConfig(skill.getId())) {
      result.fail(SkillHost.lineKey(skill), null);
      return 0;
    }
    return written;
  }

  /** One written config, or none after recording {@code item} as failed. */
  private static int written(boolean succeeded, String item, BulkResult result) {
    if (!succeeded) {
      result.fail(item, null);
    }
    return succeeded ? 1 : 0;
  }

  private static File dataFolder(String... path) {
    File folder = AdaptEnvironment.dataFile(path);
    folder.mkdirs();
    return folder;
  }

  private static int archiveFolder(File source, File destination) {
    File[] files = source.listFiles((File file) -> file.isDirectory() || file.getName().endsWith(".toml"));
    if (files == null) {
      return 0;
    }
    int archived = 0;
    for (File file : files) {
      if (file.isDirectory()) {
        archived += archiveFolder(file, new File(destination, file.getName()));
      } else if (archiveFile(file, new File(destination, file.getName()))) {
        archived++;
      }
    }
    return archived;
  }

  private static boolean archiveFile(File source, File destination) {
    try {
      destination.getParentFile().mkdirs();
      Files.copy(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING);
      return true;
    } catch (IOException e) {
      AdaptLog.warn("Failed to archive " + source.getPath() + ": " + e.getMessage());
      return false;
    }
  }
}
