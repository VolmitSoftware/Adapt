package art.arcane.adapt.command;

import art.arcane.adapt.AdaptLog;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.engine.gui.MasterworkGui;
import art.arcane.adapt.engine.gui.MutationGui;
import art.arcane.adapt.engine.world.AdaptDebugMode;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.LanguageSwitcherPort;
import art.arcane.adapt.localization.catalog.CommandRuntimeMessages;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.permission.PermissionDefault;
import art.arcane.adapt.platform.permission.PermissionHost;
import art.arcane.adapt.util.command.Feedback;
import art.arcane.adapt.util.common.format.C;
import art.arcane.adapt.util.common.misc.SoundPlayer;
import art.arcane.adapt.util.common.scheduling.Tasks;
import art.arcane.adapt.util.director.DirectorSystem;
import art.arcane.volmlib.util.director.DirectorEngineOptions;
import art.arcane.volmlib.util.director.compat.DirectorEngineFactory;
import art.arcane.volmlib.util.director.context.DirectorContextMap;
import art.arcane.volmlib.util.director.context.DirectorContextRegistry;
import art.arcane.volmlib.util.director.runtime.DirectorExecutionMode;
import art.arcane.volmlib.util.director.runtime.DirectorExecutionResult;
import art.arcane.volmlib.util.director.runtime.DirectorInvocation;
import art.arcane.volmlib.util.director.runtime.DirectorInvocationHook;
import art.arcane.volmlib.util.director.runtime.DirectorRoute;
import art.arcane.volmlib.util.director.runtime.DirectorRuntimeEngine;
import art.arcane.volmlib.util.director.runtime.DirectorRuntimeNode;
import art.arcane.volmlib.util.director.runtime.DirectorSender;
import art.arcane.volmlib.util.localization.LanguageAudience;
import art.arcane.volmlib.util.math.RNG;

import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;

/**
 * The {@code /adapt} command on every platform: the platform hands each command and tab request here with a
 * {@link CommandSource}; the words run through the Director tree rooted at {@link CommandAdapt}.
 */
public final class AdaptCommands implements DirectorInvocationHook {
  public static final String ROOT_COMMAND = "adapt";
  public static final String ROOT_PERMISSION = "adapt.main";
  static final String LANGUAGE = "language";
  private static final String PACK = "pack";
  private static final String UNMUTATE = "unmutate";
  private static final String UNMASTERWORK = "unmasterwork";
  private static final String MASTERWORK = "masterwork";
  private static final String PREVIEW = "preview";
  /** The hidden node {@code /adapt masterwork preview} runs as. */
  static final String MASTERWORK_PREVIEW = "masterworkpreview";

  private final ThreadLocal<Deque<LanguageAudience.Scope>> languageScopes = ThreadLocal.withInitial(ArrayDeque::new);
  private volatile DirectorRuntimeEngine engine;
  private volatile long grafted = -1;
  private final boolean pack;

  /** The command tree of a platform that serves the Adapt resource pack, {@code /adapt pack} included. */
  public AdaptCommands() {
    this(true);
  }

  private AdaptCommands(boolean pack) {
    this.pack = pack;
  }

  /** The command tree of a platform without the Adapt resource pack: no {@code /adapt pack}. */
  public static AdaptCommands withoutPack() {
    return new AdaptCommands(false);
  }

  /** The command permissions with the defaults plugin.yml gives them on Bukkit, for platforms without plugin.yml. */
  public static void registerPermissionDefaults(PermissionHost permissions) {
    permissions.register("adapt.main", "Allows for you to use the main command", PermissionDefault.OP);
    permissions.register("adapt.debugdump", "Allows creating and optionally uploading diagnostic reports.", PermissionDefault.OP);
    permissions.register("adapt.language.self", "Allows choosing your own language for this plugin.", PermissionDefault.TRUE);
    permissions.register("adapt.idontknowwhatimdoingiswear", "This is for the Adapt Testing command DEVELOPERS ONLY", PermissionDefault.OP);
    permissions.register("adapt.cheatitem", "Allows for you to create a Cheat Item (one time use Xp Items)", PermissionDefault.OP);
    permissions.register("adapt.give", "Allows giving any Adapt item with /adapt give", PermissionDefault.OP);
    permissions.register("adapt.boost", "Allows for you to use the Boost command to boost XP gains", PermissionDefault.OP);
    permissions.register("adapt.boost.global", "Allows boosting XP gains for every player on the server", PermissionDefault.OP);
    permissions.register("adapt.gui", "Allows opening the Adapt GUI via /adapt gui", PermissionDefault.OP);
    permissions.register("adapt.determine", "Allows directly assigning skill lines and adaptations to players", PermissionDefault.OP);
    permissions.register("adapt.debug", "Allows Adapt debug tools including debug mode and config migration", PermissionDefault.OP);
    permissions.register(CommandDebug.OTHERS_PERMISSION, "Allows turning debug mode on or off for other players", PermissionDefault.OP);
    permissions.register("adapt.configurator", "Allows using the config editor, reloading configs and resetting them to defaults", PermissionDefault.OP);
    permissions.register("adapt.effects", "Allows toggling Adapt effect visibility for yourself", PermissionDefault.TRUE);
    permissions.register("adapt.theme", "Allows choosing light or dark paper for the Adapt book", PermissionDefault.TRUE);
    permissions.register("adapt.hud", "Allows showing or hiding your own Adapt HUD lines", PermissionDefault.TRUE);
    permissions.register(MutationGui.PERMISSION, "Allows merging two of your own skills into a mutated skill", PermissionDefault.TRUE);
    permissions.register("adapt.mutate.reset", "Allows removing a player's skill mutations", PermissionDefault.OP);
    permissions.register(MasterworkGui.PERMISSION, "Allows masterworking your own skills", PermissionDefault.TRUE);
    permissions.register(MasterworkGui.RESET_PERMISSION, "Allows masterworking for others and, in debug mode, removing their masterworks", PermissionDefault.OP);
    permissions.register("adapt.clear", "Allows clearing player progression data", PermissionDefault.OP);
    permissions.register(CommandOrphans.PERMISSION, "Allows listing, refunding and deleting progress of missing addons", PermissionDefault.OP);
  }

  /** The Director tree: Adapt's own commands with every installed addon command grafted in, rebuilt when those change. */
  public DirectorRuntimeEngine engine() {
    DirectorRuntimeEngine current = engine;
    long revision = AddonCommands.revision();
    if (current != null && grafted == revision) {
      return current;
    }
    synchronized (this) {
      if (engine == null || grafted != revision) {
        DirectorRuntimeEngine built = DirectorEngineFactory.create(new CommandAdapt(), DirectorEngineOptions.builder()
            .contexts(contexts())
            .dispatcher(AdaptCommands::dispatch)
            .invocationHook(this)
            .legacyHandlers(DirectorSystem.handlers)
            .textResolver(AdaptLanguage.directorResolver())
            .build());
        if (!pack) {
          built.getRoot().getChildren().removeIf((DirectorRuntimeNode node) -> node.allNames().contains(PACK));
        }
        AddonCommandRunner.graftAll(built.getRoot());
        engine = built;
        grafted = revision;
      }
      return engine;
    }
  }

  /** Runs {@code /label args...}. */
  public void execute(CommandSource source, String label, String[] rawArgs) {
    String[] args = previewRoute(rawArgs);
    AdaptLog.verbose(() -> "Received command from %s: /%s %s".formatted(source.name(), label, String.join(" ", args)));
    if (args.length > 0 && args[0].equalsIgnoreCase(LANGUAGE)) {
      language().command(source, Arrays.copyOfRange(args, 1, args.length));
      return;
    }
    Optional<DirectorRoute> addon = addonRoute(source, label, args);
    if (addon.isPresent()) {
      if (sendHelpIfRequested(source, args) || AddonCommandRunner.run(source, addon.get())) {
        playSuccessSound(source);
      } else {
        playFailureSound(source);
      }
      return;
    }
    DirectorRoute route = engine().route(new DirectorInvocation(new SourceSender(source), label, Arrays.asList(args)));
    Optional<String> denied = route.invocable() ? deniedPermission(source, route.node()) : Optional.empty();
    if (denied.isPresent()) {
      source.sendSection(AdaptLanguage.text(CommandRuntimeMessages.MISSING_PERMISSION, trusted("permission", denied.get())));
      playFailureSound(source);
      return;
    }

    if (sendHelpIfRequested(source, args)) {
      playSuccessSound(source);
      return;
    }

    DirectorExecutionResult result = runDirector(source, label, args);
    if (result.isSuccess()) {
      playSuccessSound(source);
      return;
    }

    playFailureSound(source);
    if (result.getMessage() == null || result.getMessage().trim().isEmpty()) {
      source.sendSection(C.RED + AdaptLanguage.text(CommandRuntimeMessages.UNKNOWN_ADAPT_COMMAND));
    }
  }

  /** Suggestions for the last of {@code args}. */
  public List<String> complete(CommandSource source, String alias, String[] rawArgs) {
    String[] args = previewRoute(rawArgs);
    List<String> suggestions;
    if (args.length > 0 && args[0].equalsIgnoreCase(LANGUAGE)) {
      suggestions = language().complete(source, Arrays.copyOfRange(args, 1, args.length));
    } else if (args.length > 1 && addonRoute(source, alias, Arrays.copyOf(args, args.length - 1)).isPresent()) {
      suggestions = addonSuggestions(source, alias, args);
    } else if (args.length > 1 && args[0].equalsIgnoreCase(UNMUTATE)) {
      suggestions = heldSkillSuggestions(source, alias, args, CommandAdapt.mutationSuggestions(source, args));
    } else if (args.length > 1 && args[0].equalsIgnoreCase(UNMASTERWORK)) {
      suggestions = heldSkillSuggestions(source, alias, args, CommandAdapt.masterworkSuggestions(source, args));
    } else {
      suggestions = permittedSuggestions(source, alias, args, runDirectorTab(source, alias, args));
    }
    if (rawArgs.length == 2 && rawArgs[0].equalsIgnoreCase(MASTERWORK) && source.hasPermission(MasterworkGui.RESET_PERMISSION)
        && PREVIEW.startsWith(rawArgs[1].toLowerCase(Locale.ROOT))) {
      suggestions = new ArrayList<>(suggestions);
      suggestions.add(PREVIEW);
    }

    Optional<PlayerRef> player = source.player();
    if (player.isPresent()) {
      SoundPlayer.of(player.get()).play(player.get().location(), Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.25f, RNG.r.f(0.125f, 1.95f));
    }
    return suggestions;
  }

  /** {@code masterwork preview ...} as the words of the hidden {@link #MASTERWORK_PREVIEW} node; any other words as they are. */
  static String[] previewRoute(String[] args) {
    if (args.length < 2 || !args[0].equalsIgnoreCase(MASTERWORK) || !args[1].equalsIgnoreCase(PREVIEW)) {
      return args;
    }
    String[] routed = new String[args.length - 1];
    routed[0] = MASTERWORK_PREVIEW;
    System.arraycopy(args, 2, routed, 1, args.length - 2);
    return routed;
  }

  @Override
  public void beforeInvoke(DirectorInvocation invocation, DirectorRuntimeNode node) {
    if (invocation.getSender() instanceof SourceSender sender) {
      languageScopes.get().push(LanguageAudience.open(audience(sender.source())));
      CommandContext.touch(sender.source());
    }
  }

  @Override
  public void afterInvoke(DirectorInvocation invocation, DirectorRuntimeNode node) {
    CommandContext.remove();
    Deque<LanguageAudience.Scope> scopes = languageScopes.get();
    if (!scopes.isEmpty()) {
      scopes.pop().close();
    }
    if (scopes.isEmpty()) {
      languageScopes.remove();
    }
  }

  /** The route of {@code args} when it ends on an addon command. */
  private Optional<DirectorRoute> addonRoute(CommandSource source, String label, String[] args) {
    if (args.length == 0 || AddonCommands.installed().isEmpty()) {
      return Optional.empty();
    }
    DirectorRoute route = engine().route(new DirectorInvocation(new SourceSender(source), label, Arrays.asList(args)));
    return AddonCommandRunner.command(route).isPresent() ? Optional.of(route) : Optional.empty();
  }

  /**
   * The skill argument of {@code /adapt unmutate} and {@code /adapt unmasterwork} completes from what the target holds,
   * {@code held}, bare or as {@code skill=}; a bare word in its place also gets Director's keyed arguments. Every other
   * argument completes through Director.
   */
  private List<String> heldSkillSuggestions(CommandSource source, String alias, String[] args, List<String> held) {
    List<String> director = permittedSuggestions(source, alias, args, runDirectorTab(source, alias, args));
    String typed = args[args.length - 1];
    boolean keyed = startsWithKey(typed, CommandAdapt.SKILL_KEY);
    if (!keyed && (typed.contains("=") || skillNamed(args))) {
      return director;
    }
    List<String> suggestions = new ArrayList<>(held);
    if (!keyed) {
      for (String option : director) {
        if (option.contains("=") && !startsWithKey(option, CommandAdapt.SKILL_KEY)) {
          suggestions.add(option);
        }
      }
    }
    return suggestions;
  }

  /** True when an argument before the last one already names the skill. */
  private static boolean skillNamed(String[] args) {
    for (int i = 1; i < args.length - 1; i++) {
      if (!args[i].contains("=") || startsWithKey(args[i], CommandAdapt.SKILL_KEY)) {
        return true;
      }
    }
    return false;
  }

  private static boolean startsWithKey(String argument, String key) {
    return argument.regionMatches(true, 0, key, 0, key.length());
  }

  /** Subcommand names of an addon group come from Director; argument values of a command that runs come from here. */
  private List<String> addonSuggestions(CommandSource source, String alias, String[] args) {
    DirectorRoute route = addonRoute(source, alias, Arrays.copyOf(args, args.length - 1)).orElseThrow();
    if (AddonCommandRunner.command(route).orElseThrow().isGroup()) {
      return permittedSuggestions(source, alias, args, runDirectorTab(source, alias, args));
    }
    return AddonCommandRunner.complete(source, route, args[args.length - 1]);
  }

  /**
   * The node a command's own {@link CommandPermission} names, or its class's when the method names none. Empty for
   * groups and addon commands, which carry their permissions in their {@link art.arcane.adapt.api.command.AdaptCommand}.
   */
  static Optional<String> declaredPermission(DirectorRuntimeNode node) {
    Method method = node.getMethod();
    if (method == null || AddonCommandRunner.isGraft(node)) {
      return Optional.empty();
    }
    CommandPermission own = method.getAnnotation(CommandPermission.class);
    CommandPermission declared = own != null ? own : method.getDeclaringClass().getAnnotation(CommandPermission.class);
    return declared == null ? Optional.empty() : Optional.of(declared.value());
  }

  /** The node {@code source} lacks to run the command {@code node}, empty when it may run it. */
  static Optional<String> deniedPermission(CommandSource source, DirectorRuntimeNode node) {
    if (AddonCommandRunner.isGraft(node)) {
      return AddonCommandRunner.deniedPermission(source, node);
    }
    String needed = declaredPermission(node).orElse(ROOT_PERMISSION);
    return source.hasPermission(needed) ? Optional.empty() : Optional.of(needed);
  }

  /** True when {@code node} is a {@link DebugModeCommand} and {@code source} is a player outside debug mode. */
  private static boolean outsideDebugMode(CommandSource source, DirectorRuntimeNode node) {
    Method method = node.getMethod();
    return method != null && method.isAnnotationPresent(DebugModeCommand.class)
        && source.player().map((PlayerRef player) -> !AdaptDebugMode.isActive(player)).orElse(false);
  }

  /** True when {@code source} may run the command {@code node}, or {@code node} is a group holding one it may run. */
  static boolean permitted(CommandSource source, DirectorRuntimeNode node) {
    if (node.isInvocable()) {
      return deniedPermission(source, node).isEmpty() && !outsideDebugMode(source, node);
    }
    if (AddonCommandRunner.isGraft(node) && AddonCommandRunner.deniedPermission(source, node).isPresent()) {
      return false;
    }
    for (DirectorRuntimeNode child : node.getChildren()) {
      if (permitted(source, child)) {
        return true;
      }
    }
    return false;
  }

  /** {@code offered} without the commands {@code source} may not run, nor the arguments of one. */
  private List<String> permittedSuggestions(CommandSource source, String alias, String[] args, List<String> offered) {
    if (args.length == 0) {
      return offered;
    }
    DirectorRoute parent = engine().route(new DirectorInvocation(new SourceSender(source), alias,
        Arrays.asList(Arrays.copyOf(args, args.length - 1))));
    if (parent.invocable()) {
      return permitted(source, parent.node()) ? offered : List.of();
    }
    List<String> kept = new ArrayList<>();
    for (String option : offered) {
      Optional<DirectorRuntimeNode> child = child(parent.node(), option);
      if (child.isEmpty() || permitted(source, child.get())) {
        kept.add(option);
      }
    }
    return kept;
  }

  private static Optional<DirectorRuntimeNode> child(DirectorRuntimeNode node, String name) {
    for (DirectorRuntimeNode child : node.getChildren()) {
      for (String alias : child.allNames()) {
        if (alias.equalsIgnoreCase(name)) {
          return Optional.of(child);
        }
      }
    }
    return Optional.empty();
  }

  private static LanguageSwitcherPort language() {
    return AdaptPorts.get(LanguageSwitcherPort.class, LanguageSwitcherPort.NONE);
  }

  private static DirectorContextRegistry contexts() {
    DirectorContextRegistry contexts = new DirectorContextRegistry();
    contexts.register(CommandSource.class, (DirectorInvocation invocation, DirectorContextMap map) ->
        invocation.getSender() instanceof SourceSender sender ? sender.source() : null);
    return contexts;
  }

  private static void dispatch(DirectorExecutionMode mode, Runnable runnable) {
    if (mode == DirectorExecutionMode.SYNC) {
      Tasks.s(runnable);
    } else {
      runnable.run();
    }
  }

  private boolean sendHelpIfRequested(CommandSource source, String[] args) {
    try (LanguageAudience.Scope audience = LanguageAudience.open(audience(source))) {
      return AdaptPorts.get(CommandHelpPort.class, CommandHelpPort.NONE).help(source, engine(), Arrays.asList(args),
          (DirectorRuntimeNode node) -> permitted(source, node));
    }
  }

  private DirectorExecutionResult runDirector(CommandSource source, String label, String[] args) {
    try (LanguageAudience.Scope audience = LanguageAudience.open(audience(source))) {
      return engine().execute(new DirectorInvocation(new SourceSender(source), label, Arrays.asList(args)));
    } catch (Throwable e) {
      AdaptLog.error("/" + label + " " + String.join(" ", args) + " failed", e);
      Feedback failed = CommandTargetExecutor.failed(e);
      failed.send(source);
      return DirectorExecutionResult.failure(String.join("\n", failed.messages()));
    }
  }

  private List<String> runDirectorTab(CommandSource source, String alias, String[] args) {
    try (LanguageAudience.Scope audience = LanguageAudience.open(audience(source))) {
      return engine().tabComplete(new DirectorInvocation(new SourceSender(source), alias, Arrays.asList(args)));
    } catch (Throwable e) {
      AdaptLog.warn("Director tab completion failed: " + e.getClass().getSimpleName() + " " + e.getMessage());
      return List.of();
    }
  }

  private static UUID audience(CommandSource source) {
    return source.player().map(PlayerRef::uuid).orElse(null);
  }

  private static void playFailureSound(CommandSource source) {
    Optional<PlayerRef> player = source.player();
    if (player.isPresent()) {
      SoundPlayer sp = SoundPlayer.of(player.get());
      sp.play(player.get().location(), Sounds.BLOCK_RESPAWN_ANCHOR_DEPLETE, 0.77f, 0.25f);
      sp.play(player.get().location(), Sounds.BLOCK_BEACON_DEACTIVATE, 0.2f, 0.45f);
    }
  }

  private static void playSuccessSound(CommandSource source) {
    Optional<PlayerRef> player = source.player();
    if (player.isPresent()) {
      SoundPlayer sp = SoundPlayer.of(player.get());
      sp.play(player.get().location(), Sounds.BLOCK_AMETHYST_CLUSTER_BREAK, 0.77f, 1.65f);
      sp.play(player.get().location(), Sounds.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.125f, 2.99f);
    }
  }

  /** Director's own refusals reach the source as plain text. */
  private record SourceSender(CommandSource source) implements DirectorSender {
    @Override
    public String getName() {
      return source.name();
    }

    @Override
    public boolean isPlayer() {
      return source.player().isPresent();
    }

    @Override
    public void sendMessage(String message) {
      if (message != null && !message.trim().isEmpty()) {
        source.sendLiteral(message);
      }
    }
  }
}
