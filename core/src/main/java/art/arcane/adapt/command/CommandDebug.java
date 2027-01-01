package art.arcane.adapt.command;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptLog;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.client.protocol.ClientCapability;
import art.arcane.adapt.client.server.ClientUiService;
import art.arcane.adapt.engine.player.EnginePlayerProfile;
import art.arcane.adapt.engine.skill.UsePermissions;
import art.arcane.adapt.engine.telemetry.AbilityCheckTelemetry;
import art.arcane.adapt.engine.world.AdaptDebugMode;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.CommandRuntimeMessages;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.SlowPosts;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.command.FConst;
import art.arcane.adapt.util.common.misc.SoundPlayer;
import art.arcane.adapt.util.director.handlers.ParticleHandler;
import art.arcane.adapt.util.director.specialhandlers.NullablePlayerHandler;
import art.arcane.volmlib.util.director.DirectorOrigin;
import art.arcane.volmlib.util.director.annotations.Director;
import art.arcane.volmlib.util.director.annotations.Param;
import art.arcane.volmlib.util.localization.TextKey;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;
import static art.arcane.volmlib.util.localization.MessageArgument.untrusted;

@CommandPermission("adapt.idontknowwhatimdoingiswear")
@Director(name = "debug", origin = DirectorOrigin.BOTH, description = "Adapt Debug Command", aliases = {"dev"}, descriptionKey = "adapt.command.help.adapt_debug_command")
public class CommandDebug {
  static final String OTHERS_PERMISSION = "adapt.debug.others";

  @CommandPermission(AdaptDebugDump.PERMISSION)
  @Director(name = "dump", sync = true, description = "Create and optionally upload a diagnostic report", descriptionKey = "adapt.command.help.debug_dump")
  public void dump(
    @Param(name = "upload", defaultValue = "true", description = "Upload the report to mclo.gs", descriptionKey = "adapt.command.help.debug_upload") boolean upload,
    @Param(name = "sender", contextual = true) CommandSource sender
  ) {
    AdaptPorts.get(DebugDumpPort.class, DebugDumpPort.NONE).request(sender, upload);
  }

  @CommandPermission("adapt.debug")
  @Director(name = "mode", description = "Toggle debug mode: reveals every skill and adaptation and makes learning free and uncapped", descriptionKey = "adapt.command.help.toggle_debug_mode_reveals_every_skill_and_adaptation_and_makes_learning_free_and_uncapped")
  public void mode(
      @Param(description = "Explicit on/off state, omit to toggle", defaultValue = CommandSupport.TOGGLE, descriptionKey = "adapt.command.help.explicit_on_off_state_omit_to_toggle")
      String enabled,
      @Param(description = "Target player, defaults to you", defaultValue = "---", customHandler = NullablePlayerHandler.class, descriptionKey = "adapt.command.help.target_player_defaults_to_you")
      PlayerRef player
  ) {
    CommandSource sender = CommandContext.source();
    PlayerRef targetPlayer = CommandSupport.targetPlayer(player, sender);
    if (targetPlayer == null) {
      return;
    }
    boolean self = sender.player().map((PlayerRef own) -> own.uuid().equals(targetPlayer.uuid())).orElse(false);
    if (!self && !sender.hasPermission(OTHERS_PERMISSION)) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.MISSING_PERMISSION,
          trusted("permission", OTHERS_PERMISSION))).send(sender);
      return;
    }
    CommandSupport.Toggle toggle = CommandSupport.Toggle.parse(enabled);
    if (toggle == null) {
      FConst.error(AdaptLanguage.text(CommandRuntimeMessages.UNKNOWN_TOGGLE_STATE, untrusted("state", enabled))).send(sender);
      return;
    }
    CommandTargetExecutor.run(targetPlayer, () -> {
      UUID targetId = targetPlayer.uuid();
      boolean on = toggle.from(AdaptDebugMode.isActive(targetId));
      AdaptDebugMode.setActive(targetId, on);
      CommandTargetExecutor.send(sender, FConst.success(AdaptLanguage.text(
          on ? CommandRuntimeMessages.DEBUG_ENABLED : CommandRuntimeMessages.DEBUG_DISABLED,
          untrusted("player", targetPlayer.name()))));
    }, sender);
  }

  @Director(description = "Toggle verbose mode", descriptionKey = "adapt.command.help.toggle_verbose_mode")
  public void verbose() {
    AdaptConfig.get().setVerbose(!AdaptConfig.get().isVerbose());
    FConst.success(AdaptLanguage.text(AdaptConfig.get().isVerbose()
        ? CommandRuntimeMessages.VERBOSE_ENABLED
        : CommandRuntimeMessages.VERBOSE_DISABLED)).send(CommandContext.source());
  }

  @CommandPermission("adapt.debug")
  @Director(description = "Show a player's Adapt client UI status and power use", descriptionKey = "adapt.command.help.show_client_ui_status")
  public void client(
      @Param(description = "Target player, defaults to you", defaultValue = "---", customHandler = NullablePlayerHandler.class, descriptionKey = "adapt.command.help.target_player_defaults_to_you")
      PlayerRef player
  ) {
    CommandSource sender = CommandContext.source();
    PlayerRef targetPlayer = CommandSupport.targetPlayer(player, sender);
    if (targetPlayer == null) {
      return;
    }
    ClientUiService service = ClientUiService.current();
    Optional<ClientCapability> capability = service == null ? Optional.empty() : service.capability(targetPlayer.uuid());
    if (capability.isEmpty()) {
      FConst.info(AdaptLanguage.text(CommandRuntimeMessages.CLIENT_UI_ABSENT, untrusted("player", targetPlayer.name())))
          .send(sender);
    } else {
      FConst.success(AdaptLanguage.text(
          CommandRuntimeMessages.CLIENT_UI_NEGOTIATED,
          untrusted("player", targetPlayer.name()),
          trusted("version", capability.get().version()),
          trusted("capabilities", String.join(", ", ClientUiService.capabilityNames(capability.get().mask())))
      )).send(sender);
    }
    EnginePlayerProfile profile = CommandSupport.readyProfile(targetPlayer, sender);
    if (profile == null) {
      return;
    }
    for (String line : powerReport(profile.runtime().getData(), targetPlayer.name())) {
      FConst.info(line).send(sender);
    }
  }

  /** The player's power use, then every stored adaptation with a level and whether it takes a power slot. */
  static List<String> powerReport(PlayerData data, String playerName) {
    Set<String> held = new HashSet<>();
    for (PlayerData.HeldAdaptation adaptation : data.heldAdaptations()) {
      held.add(adaptation.line() + ":" + adaptation.adaptation().getId().toString());
    }
    List<String> report = new ArrayList<>();
    report.add(AdaptLanguage.text(CommandRuntimeMessages.POWER_USAGE, untrusted("player", playerName),
        trusted("used", held.size()), trusted("max", data.getMaxPower())));
    for (String lineId : new TreeSet<>(data.getSkillLines().keySet())) {
      PlayerSkillLine line = data.getSkillLines().get(lineId);
      if (line == null) {
        continue;
      }
      for (String adaptationId : new TreeSet<>(line.getAdaptations().keySet())) {
        int level = line.getAdaptationLevel(adaptationId);
        if (level <= 0) {
          continue;
        }
        TextKey status = held.contains(lineId + ":" + adaptationId) ? CommandRuntimeMessages.POWER_HELD : CommandRuntimeMessages.POWER_FREE;
        report.add(AdaptLanguage.text(status, untrusted("skill", lineId), untrusted("adaptation", adaptationId),
            trusted("level", level)));
      }
    }
    return report;
  }

  @Director(name = "adaptation-permissions", description = "Print the use permission of every adaptation to the console", descriptionKey = "adapt.command.help.debug_adaptation_permissions")
  public void adaptationPermissions() {
    StringBuilder builder = new StringBuilder();
    CommandSupport.registry().getSkills().forEach(skill -> skill.getAdaptations().forEach(adaptation -> builder
        .append(UsePermissions.useNode(adaptation.getId()))
        .append("\n")));
    AdaptLog.info("Permissions: \n" + builder);
    FConst.success(AdaptLanguage.text(CommandRuntimeMessages.PERMISSIONS_PRINTED)).send(CommandContext.source());
  }

  @Director(name = "skill-permissions", description = "Print the use permission of every skill to the console", descriptionKey = "adapt.command.help.debug_skill_permissions")
  public void skillPermissions() {
    StringBuilder builder = new StringBuilder();
    CommandSupport.registry().getSkills().forEach(skill -> builder
        .append(UsePermissions.useNode(skill.getId()))
        .append("\n"));
    AdaptLog.info("Permissions: \n" + builder);
    FConst.success(AdaptLanguage.text(CommandRuntimeMessages.PERMISSIONS_PRINTED)).send(CommandContext.source());
  }

  @Director(name = "particle", origin = DirectorOrigin.PLAYER, description = "Summon a particle at your location for testing!", descriptionKey = "adapt.command.help.summon_a_particle_at_your_location_for_testing")
  public void particle(@Param(description = "Particle type to spawn", descriptionKey = "adapt.command.help.particle_type_to_spawn") ParticleSpec particle) {
    PlayerRef player = CommandContext.player();
    String dataType = AdaptCore.platform().host().registries().particleDataType(particle.type());
    if (dataType != null) {
      FConst.error(AdaptLanguage.text(
          CommandRuntimeMessages.PARTICLE_DATA_REQUIRED,
          untrusted("particle", new ParticleHandler().toString(particle)),
          untrusted("type", dataType)
      )).send(CommandContext.source());
      return;
    }
    AdaptCore.platform().fx().particle(player, particle, player.location().x(), player.location().y(), player.location().z(),
        10, 0.5D, 0.5D, 0.5D, 1D, false);
  }

  @Director(name = "sound", origin = DirectorOrigin.PLAYER, description = "Play a sound at your location for testing!", descriptionKey = "adapt.command.help.play_a_sound_at_your_location_for_testing")
  public void sound(@Param(description = "Sound to play", descriptionKey = "adapt.command.help.sound_to_play") Id sound) {
    SoundPlayer sp = SoundPlayer.of(CommandContext.player());
    sp.play(CommandContext.player().location(), sound, 1, 1);
  }

  @Director(description = "Show Adapt ticker hotspots", descriptionKey = "adapt.command.help.show_adapt_ticker_hotspots")
  public void perf(
      @Param(description = "Top results to print", defaultValue = "12", descriptionKey = "adapt.command.help.top_results_to_print")
      int top,
      @Param(description = "Reset metrics after printing", defaultValue = "false", descriptionKey = "adapt.command.help.reset_metrics_after_printing")
      boolean reset
  ) {
    long now = System.currentTimeMillis();
    long checksPerSecond = AbilityCheckTelemetry.checksPerSecond(now);
    long successfulPerSecond = AbilityCheckTelemetry.successfulChecksPerSecond(now);
    long checksPerMinute = AbilityCheckTelemetry.checksPerMinute(now);
    long successfulPerMinute = AbilityCheckTelemetry.successfulChecksPerMinute(now);
    long cacheHits = AbilityCheckTelemetry.cacheHitsPerMinute(now);
    long cacheMisses = AbilityCheckTelemetry.cacheMissesPerMinute(now);
    double cacheHitRatio = AbilityCheckTelemetry.cacheHitRatio(now) * 100D;
    double averageMicros = AbilityCheckTelemetry.averageCheckMicros(now);
    double timingMillisPerSecond = AbilityCheckTelemetry.estimatedTimingMillisPerSecond(now);
    double timingBudgetPercent = AbilityCheckTelemetry.timingBudgetPercent(now);

    FConst.info(AdaptLanguage.text(
        CommandRuntimeMessages.PERF_ABILITY_CHECKS,
        trusted("perSecond", checksPerSecond),
        trusted("perMinute", checksPerMinute)
    )).send(CommandContext.source());
    FConst.info(AdaptLanguage.text(
        CommandRuntimeMessages.PERF_SUCCESSFUL_CHECKS,
        trusted("perSecond", successfulPerSecond),
        trusted("perMinute", successfulPerMinute)
    )).send(CommandContext.source());
    FConst.info(AdaptLanguage.text(
        CommandRuntimeMessages.PERF_CACHE_HIT_RATIO,
        trusted("ratio", String.format(Locale.US, "%.1f%%", cacheHitRatio)),
        trusted("hits", cacheHits),
        trusted("misses", cacheMisses)
    )).send(CommandContext.source());
    FConst.info(AdaptLanguage.text(
        CommandRuntimeMessages.PERF_TIMING_BUDGET,
        trusted("percent", String.format(Locale.US, "%.2f%%", timingBudgetPercent)),
        trusted("millisPerSecond", String.format(Locale.US, "%.2fms/s", timingMillisPerSecond)),
        trusted("microsPerCheck", String.format(Locale.US, "%.1fus/check", averageMicros))
    )).send(CommandContext.source());

    List<String> lines = AdaptCore.get().getTicker().topMetrics(top);
    long windowMs = AdaptCore.get().getTicker().getMetricsWindowMs();
    FConst.success(AdaptLanguage.text(
        CommandRuntimeMessages.PERF_TICKER_WINDOW,
        trusted("window", windowMs)
    )).send(CommandContext.source());
    if (lines.isEmpty()) {
      FConst.success(AdaptLanguage.text(CommandRuntimeMessages.PERF_NO_METRICS))
          .send(CommandContext.source());
    } else {
      lines.forEach(line -> FConst.info(line).send(CommandContext.source()));
    }
    SlowPosts slowPosts = SlowPosts.of(AdaptCore.get().getRegistrar().bus());
    slowPosts.recent(top).forEach((SlowPosts.Sample sample) -> FConst.info(sample.toString()).send(CommandContext.source()));

    if (reset) {
      AdaptCore.get().getTicker().resetMetrics();
      AbilityCheckTelemetry.clear();
      slowPosts.clear();
      FConst.success(AdaptLanguage.text(CommandRuntimeMessages.PERF_RESET))
          .send(CommandContext.source());
    }
  }
}
