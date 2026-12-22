package art.arcane.adapt.content.golem;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.event.EventSubscription;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.service.ServiceRegistration;
import art.arcane.adapt.content.golem.node.NodeService;
import art.arcane.adapt.content.golem.node.NodeSettings;
import art.arcane.adapt.content.golem.node.NodeWeavingPolicy;
import art.arcane.adapt.content.golem.node.NodeWork;
import art.arcane.adapt.content.golem.plinth.PlinthHost;
import art.arcane.adapt.content.golem.plinth.PlinthService;
import art.arcane.adapt.content.golem.plinth.PlinthSettings;
import art.arcane.adapt.content.golem.reveal.GolemLabelPolicy;
import art.arcane.adapt.content.golem.reveal.RevealService;
import art.arcane.adapt.content.golem.reveal.RevealSettings;
import art.arcane.adapt.content.adaptation.discovery.EntityInsight;
import art.arcane.adapt.api.ability.MinionKind;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

public final class GolemancyRuntime {
  private static final MinionKind MINION_KIND = new BoundGolemKind();

  private static final GolemTargetPolicy COMPANION = new CompanionTargetPolicy();
  private static final Map<GolemCoreType, GolemTargetPolicy> TARGET_POLICIES = new ConcurrentHashMap<>();
  private static final Map<Id, Predicate<EntityRef>> EXCLUSIONS = new ConcurrentHashMap<>();
  private static final List<BiConsumer<UUID, GolemHandle>> UNBIND_LISTENERS = new CopyOnWriteArrayList<>();
  private static final AtomicLong WORK_RATE_IDS = new AtomicLong();
  private static volatile ServiceRegistration minionKind;
  private static volatile GolemRegistry registry;
  private static volatile ContainerLids lids;
  private static volatile EventSubscription namesSubscription;
  private static volatile EventSubscription lidsSubscription;
  private static volatile GolemBrains brains;
  private static volatile GolemSettings settings = GolemSettings.defaults();
  private static volatile GolemBrainSettings brainSettings = GolemBrainSettings.defaults();
  private static volatile GolemWorkSettings workSettings = GolemWorkSettings.defaults();
  private static volatile GolemTaskBoards boards;
  private static volatile RevealService reveal;
  private static volatile GolemNames names;
  private static volatile RevealSettings revealSettings = RevealSettings.defaults();
  private static volatile NodeService nodes;
  private static volatile NodeSettings nodeSettings = NodeSettings.defaults();
  private static volatile NodeWeavingPolicy nodeWeaving;
  private static volatile PlinthService plinths;
  private static volatile PlinthSettings plinthSettings = PlinthSettings.defaults();
  private static volatile PlinthHost plinthHost;
  private static volatile Adaptation<?> protectionPolicy;
  private static volatile GolemLabelPolicy labelPolicy;
  private static volatile GolemBindListener bindListener = (owner, handle) -> {
  };

  private GolemancyRuntime() {
  }

  public static synchronized void startRuntime() {
    if (minionKind == null) {
      minionKind = Minions.register(MINION_KIND);
    }
    if (registry != null) {
      return;
    }
    GolemNames createdNames = new GolemNames();
    names = createdNames;
    createdNames.start();
    namesSubscription = AdaptApi.events().subscribe(createdNames);
    ContainerLids createdLids = ContainerLids.create();
    lidsSubscription = AdaptApi.events().subscribe(createdLids);
    lids = createdLids;
    GolemPlatform platform = new LiveGolemPlatform(createdLids);
    GolemTaskBoards createdBoards = new GolemTaskBoards(key -> nodes().flatMap(service -> service.node(key)));
    GolemBrains createdBrains = new GolemBrains(new GolemBrain.Context(platform, GolemancyRuntime::brainSettings, GolemancyRuntime::targetPolicy,
        GolemancyRuntime::workSettings, createdBoards::board), GolemancyRuntime::controllerFor);
    boards = createdBoards;
    GolemRegistry created = new GolemRegistry(platform, GolemancyRuntime::settings, createdBrains);
    created.activateRuntime();
    brains = createdBrains;
    registry = created;
    adoptLoaded(created);
    created.joinOnlineOwners();
    RevealService createdReveal = new RevealService(GolemancyRuntime::revealSettings);
    createdReveal.activateRuntime();
    reveal = createdReveal;
    EntityInsight.register(createdReveal);
    NodeService createdNodes = NodeService.create(GolemancyRuntime::nodeSettings, GolemancyRuntime::revealSettings);
    createdNodes.setScanHook(NodeWork.create(createdBoards, createdNodes));
    createdNodes.activateRuntime();
    nodes = createdNodes;
    PlinthService createdPlinths = PlinthService.create(GolemancyRuntime::plinthSettings, () -> plinthHost);
    createdPlinths.activateRuntime();
    plinths = createdPlinths;
    if (!AdaptApi.scheduler().isRegionized()) {
      createdNodes.indexLoadedChunks();
      createdPlinths.indexLoadedChunks();
    }
  }

  public static boolean shutdown(long timeoutMillis) {
    TemporaryCompanions.clear();
    GolemRegistry local;
    ContainerLids localLids;
    RevealService localReveal;
    NodeService localNodes;
    PlinthService localPlinths;
    EventSubscription localLidsSubscription;
    EventSubscription localNamesSubscription;
    synchronized (GolemancyRuntime.class) {
      if (minionKind != null) {
        minionKind.withdraw();
        minionKind = null;
      }
      local = registry;
      registry = null;
      localLids = lids;
      lids = null;
      localLidsSubscription = lidsSubscription;
      lidsSubscription = null;
      localNamesSubscription = namesSubscription;
      namesSubscription = null;
      brains = null;
      localReveal = reveal;
      reveal = null;
      names = null;
      localNodes = nodes;
      nodes = null;
      localPlinths = plinths;
      plinths = null;
      boards = null;
    }
    if (localLidsSubscription != null) {
      localLidsSubscription.unsubscribe();
    }
    if (localLids != null) {
      localLids.shutdown();
    }
    if (localPlinths != null) {
      localPlinths.shutdown();
    }
    if (localNodes != null) {
      localNodes.shutdown();
    }
    if (localNamesSubscription != null) {
      localNamesSubscription.unsubscribe();
    }
    if (localReveal != null) {
      EntityInsight.unregister(localReveal);
      localReveal.shutdown();
    }
    if (local == null) {
      return true;
    }
    boolean flushed;
    try {
      flushed = local.flushAll(timeoutMillis);
    } catch (RuntimeException failure) {
      AdaptApi.log().error("Bound golem shutdown flush failed.", failure);
      flushed = false;
    }
    local.unregister();
    return flushed;
  }

  public static Optional<GolemRegistry> registry() {
    return Optional.ofNullable(registry);
  }

  public static Optional<GolemHandle> handle(EntityRef entity) {
    GolemRegistry local = registry;
    return local == null ? Optional.empty() : local.handle(entity);
  }

  /** Owner of a bound golem, or null when {@code golem} is not one. */
  public static @Nullable UUID owner(EntityRef golem) {
    return golem == null ? null : handle(golem).map(GolemHandle::owner).orElse(null);
  }

  /**
   * Runs {@code job} on a bound, awake Breaker or Gatherer golem as its owner. The plan is saved on the golem and reloaded
   * through the loader registered with {@link #jobKind} when it wakes. False when the golem cannot take it, is already on a
   * job, or the kind is not registered.
   */
  public static boolean assignJob(GolemHandle golem, GolemJob job) {
    return GolemAssignedJobs.assign(golem, job);
  }

  /** Drops the golem's assigned job and its saved plan; true when one was running. */
  public static boolean cancelJob(GolemHandle golem) {
    return GolemAssignedJobs.cancel(golem);
  }

  /** Registers how {@code kind} reloads a saved plan from the text its {@link GolemJob#save} wrote. */
  public static Subscription jobKind(Id kind, Function<String, GolemJob> loader) {
    return GolemAssignedJobs.kind(kind, loader);
  }

  /**
   * Has a mob that is not a golem answer the owner's Follow, Hold and Sic until {@code expiresAt} (epoch millis) without a
   * roster entry or cap slot. It is dropped on expiry, death, the owner's logout, a world change or past 48 blocks.
   * False when the mob is a golem, invalid, already expired or already hired by another owner.
   */
  public static boolean registerTemporaryCompanion(MobRef mob, UUID owner, long expiresAt) {
    return TemporaryCompanions.register(mob, owner, expiresAt);
  }

  /** Called with the mob and its owner when a temporary companion is dropped for any reason. */
  public static void onTemporaryCompanionEnd(BiConsumer<MobRef, UUID> listener) {
    TemporaryCompanions.onEnded(Objects.requireNonNull(listener));
  }

  /** Binding, Golem Mending and Stasis packing skip entities {@code excluded} claims; a second call under {@code source} replaces it. */
  public static void exclude(Id source, Predicate<EntityRef> excluded) {
    EXCLUSIONS.put(Objects.requireNonNull(source), Objects.requireNonNull(excluded));
  }

  public static void clearExclusion(Id source) {
    EXCLUSIONS.remove(source);
  }

  public static boolean excluded(EntityRef entity) {
    if (entity == null || EXCLUSIONS.isEmpty()) {
      return false;
    }
    for (Predicate<EntityRef> exclusion : EXCLUSIONS.values()) {
      if (exclusion.test(entity)) {
        return true;
      }
    }
    return false;
  }

  /** Called with the owner and handle when a bound golem is released or dies. */
  public static Subscription onUnbind(BiConsumer<UUID, GolemHandle> listener) {
    BiConsumer<UUID, GolemHandle> registered = Objects.requireNonNull(listener);
    UNBIND_LISTENERS.add(registered);
    return () -> UNBIND_LISTENERS.remove(registered);
  }

  static void unbound(GolemHandle handle) {
    for (BiConsumer<UUID, GolemHandle> listener : UNBIND_LISTENERS) {
      try {
        listener.accept(handle.owner(), handle);
      } catch (RuntimeException failure) {
        AdaptApi.log().error("Golem unbind listener failed for bound golem " + handle.id() + ".", failure);
      }
    }
  }

  /** Multiplies a golem's work speed; 2 halves its work interval. Non-positive or non-finite results count as 1. */
  public static Subscription workRate(ToDoubleFunction<GolemHandle> multiplier) {
    Objects.requireNonNull(multiplier);
    String id = "work_rate_" + WORK_RATE_IDS.incrementAndGet();
    GolemWorkSpeed.Source source = new GolemWorkSpeed.Source() {
      @Override
      public String id() {
        return id;
      }

      @Override
      public double intervalMultiplier(GolemHandle handle) {
        double rate = multiplier.applyAsDouble(handle);
        return Double.isFinite(rate) && rate > 0D ? 1D / rate : 1D;
      }
    };
    GolemWorkSpeed.register(source);
    return () -> GolemWorkSpeed.unregister(source);
  }

  public static Optional<GolemBrain> brain(EntityRef entity) {
    GolemBrains local = brains;
    return local == null ? Optional.empty() : local.brain(entity);
  }

  public static Optional<RevealService> reveal() {
    return Optional.ofNullable(reveal);
  }

  public static Optional<GolemNames> names() {
    return Optional.ofNullable(names);
  }

  public static Optional<NodeService> nodes() {
    return Optional.ofNullable(nodes);
  }

  public static Optional<GolemTaskBoards> boards() {
    return Optional.ofNullable(boards);
  }

  public static GolemWorkSettings workSettings() {
    return workSettings;
  }

  public static void configureWork(GolemWorkSettings next) {
    workSettings = Objects.requireNonNull(next);
  }

  public static NodeSettings nodeSettings() {
    return nodeSettings;
  }

  public static void configureNodes(NodeSettings next) {
    nodeSettings = Objects.requireNonNull(next);
  }

  public static Optional<NodeWeavingPolicy> nodeWeaving() {
    return Optional.ofNullable(nodeWeaving);
  }

  public static void setNodeWeaving(NodeWeavingPolicy policy) {
    nodeWeaving = Objects.requireNonNull(policy);
  }

  /** Drops {@code policy} if it is still the installed node weaving. */
  public static synchronized void clearNodeWeaving(NodeWeavingPolicy policy) {
    if (nodeWeaving == policy) {
      nodeWeaving = null;
    }
  }

  public static Optional<PlinthService> plinths() {
    return Optional.ofNullable(plinths);
  }

  public static PlinthSettings plinthSettings() {
    return plinthSettings;
  }

  public static void configurePlinths(PlinthSettings next) {
    plinthSettings = Objects.requireNonNull(next);
  }

  public static void setPlinthHost(PlinthHost host) {
    plinthHost = Objects.requireNonNull(host);
  }

  public static GolemSettings settings() {
    return settings;
  }

  public static GolemBrainSettings brainSettings() {
    return brainSettings;
  }

  public static void configureBrain(GolemBrainSettings next) {
    brainSettings = Objects.requireNonNull(next);
  }

  public static GolemTargetPolicy targetPolicy(List<GolemCoreType> cores) {
    for (GolemCoreType core : cores) {
      GolemTargetPolicy policy = TARGET_POLICIES.get(core);
      if (policy != null) {
        return policy;
      }
    }
    return COMPANION;
  }

  public static void setTargetPolicy(GolemCoreType core, GolemTargetPolicy policy) {
    TARGET_POLICIES.put(Objects.requireNonNull(core), Objects.requireNonNull(policy));
  }

  public static void clearTargetPolicy(GolemCoreType core, GolemTargetPolicy policy) {
    TARGET_POLICIES.remove(Objects.requireNonNull(core), Objects.requireNonNull(policy));
  }

  public static RevealSettings revealSettings() {
    return revealSettings;
  }

  public static Optional<Adaptation<?>> protectionPolicy() {
    return Optional.ofNullable(protectionPolicy);
  }

  public static void setProtectionPolicy(Adaptation<?> policy) {
    protectionPolicy = Objects.requireNonNull(policy);
  }

  public static Optional<GolemLabelPolicy> labelPolicy() {
    return Optional.ofNullable(labelPolicy);
  }

  public static void setLabelPolicy(GolemLabelPolicy policy) {
    labelPolicy = Objects.requireNonNull(policy);
  }

  public static GolemBindListener bindListener() {
    return bindListener;
  }

  public static void setBindListener(GolemBindListener listener) {
    bindListener = Objects.requireNonNull(listener);
  }

  public static void configure(GolemSettings next) {
    GolemSettings previous = settings;
    settings = Objects.requireNonNull(next);
    GolemRegistry local = registry;
    if (local != null && next.serverMaxActiveGolems() < previous.serverMaxActiveGolems()) {
      local.enforceCap();
    }
  }

  public static void configureReveal(RevealSettings next) {
    revealSettings = Objects.requireNonNull(next);
    RevealService local = reveal;
    if (local != null) {
      local.setInterval(next.pollMillis());
    }
  }

  static Optional<GolemController> controllerFor(GolemHandle handle) {
    MobRef golem = handle.entity();
    return switch (handle.body()) {
      case COPPER -> GolemBody.COPPER.entityType().equals(golem.type())
          ? Optional.of(new CopperGolemController(golem, () -> brainSettings.copperRepathTicks()))
          : Optional.empty();
      case FROST, IRON, BONE -> goalsOf(golem).map(goals -> new GoalGolemController(golem, handle.body(), goals));
    };
  }

  private static Optional<MobGoalsRef> goalsOf(MobRef golem) {
    try {
      return Optional.of(golem.goals());
    } catch (IllegalStateException unsupported) {
      return Optional.empty();
    }
  }

  private static void adoptLoaded(GolemRegistry target) {
    if (AdaptApi.scheduler().isRegionized()) {
      return;
    }
    for (WorldRef world : AdaptApi.platform().host().worlds()) {
      for (EntityRef entity : world.entities()) {
        if (entity instanceof MobRef mob && GolemRegistry.adoptable(mob)) {
          target.adopt(mob);
        }
      }
    }
  }
}
