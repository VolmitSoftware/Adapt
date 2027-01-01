package art.arcane.adapt.engine;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.RunsWithoutLearnedAdaptation;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.engine.telemetry.AbilityCheckTelemetry;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.event.AdaptEventBus;
import art.arcane.adapt.platform.event.AnnotatedHandlers;
import art.arcane.adapt.platform.event.CancellableEvent;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.HandlerMethod;
import art.arcane.adapt.platform.event.LearnerRoutes;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ComponentRegistrarGatingTest {

  public static class TestEvent extends AdaptEvent {
  }

  public static class OtherEvent extends AdaptEvent {
  }

  public static class TestCancellableEvent extends CancellableEvent {
  }

  public static class PublicListener {
    final AtomicInteger hits = new AtomicInteger();

    @Handle
    public void onTest(TestEvent e) {
      hits.incrementAndGet();
    }
  }

  public static class PrivateListener {
    final AtomicInteger hits = new AtomicInteger();

    @Handle
    private void onTest(TestEvent e) {
      hits.incrementAndGet();
    }
  }

  public static class ThrowingListener {
    @Handle
    public void onTest(TestEvent e) {
      throw new IllegalStateException("boom");
    }
  }

  public abstract static class InteractAdaptation implements Adaptation<AdaptationConfig> {
    static final AtomicInteger HITS = new AtomicInteger();

    @Handle
    public void onInteract(PlayerInteractEvent e) {
      HITS.incrementAndGet();
    }

    @Override
    public Id getId() {
      return Id.adapt("interact-adaptation");
    }
  }

  public abstract static class RawInteractAdaptation implements Adaptation<AdaptationConfig> {
    static final AtomicInteger HITS = new AtomicInteger();

    @Handle
    @ReceiveCancelledEvents
    public void onInteract(PlayerInteractEvent e) {
      HITS.incrementAndGet();
    }

    @Override
    public Id getId() {
      return Id.adapt("raw-interact-adaptation");
    }
  }

  public static class PolicyHandlers {
    @Handle
    public void onInteract(PlayerInteractEvent e) {
    }

    @Handle
    @ReceiveCancelledEvents
    public void onInteractRaw(PlayerInteractEvent e) {
    }

    @Handle(ignoreCancelled = false)
    public void onCancellable(TestCancellableEvent e) {
    }

    @Handle
    @ReceiveCancelledEvents
    public void onCancellableRaw(TestCancellableEvent e) {
    }

    @Handle(ignoreCancelled = true)
    public void onPlain(TestEvent e) {
    }
  }

  public abstract static class MeasuredAdaptationListener implements Adaptation<AdaptationConfig> {
    @Handle
    public void onTest(TestEvent event) {
    }

    @Override
    public Id getId() {
      return Id.adapt("measured-listener");
    }
  }

  public abstract static class MoveAdaptationListener implements Adaptation<AdaptationConfig> {
    static final AtomicInteger HITS = new AtomicInteger();

    @Handle
    public void onMove(PlayerMoveEvent event) {
      HITS.incrementAndGet();
    }

    @Handle
    public void onJump(PlayerJumpEvent event) {
      HITS.incrementAndGet();
    }

    @Override
    public Id getId() {
      return Id.adapt("gated-move-listener");
    }
  }

  public abstract static class ExemptMoveAdaptationListener implements Adaptation<AdaptationConfig> {
    static final AtomicInteger HITS = new AtomicInteger();

    @Handle
    @RunsWithoutLearnedAdaptation
    public void onMove(PlayerMoveEvent event) {
      HITS.incrementAndGet();
    }

    @Override
    public Id getId() {
      return Id.adapt("exempt-move-listener");
    }
  }

  public abstract static class MoveSkillListener implements Skill<SkillConfig> {
    @Handle
    public void onMove(PlayerMoveEvent event) {
    }

    @Override
    public Id getId() {
      return Id.adapt("gated-move-skill");
    }
  }

  public abstract static class BoundSignature extends Signature<Signature.Config> implements LearnerRoutes.OptIn {
    protected BoundSignature(MutationSlot slot) {
      super(slot);
    }

    @LearnerOnly(Actor.DAMAGER)
    @Handle(priority = EventPriority.HIGHEST)
    public void strike(EntityDamageByEntityEvent event) {
    }

    @LearnerOnly(Actor.VICTIM)
    @Handle
    public void protect(EntityDamageEvent event) {
    }

    @LearnerOnly(Actor.PLAYER)
    @Handle
    public void mine(BlockBreakEvent event) {
    }

    @LearnerOnly(Actor.PLAYER)
    @Handle
    public void use(PlayerInteractEvent event) {
    }

    @Handle
    public void observe(EntityDamageByEntityEvent event) {
    }
  }

  public abstract static class LateClickSignature extends Signature<Signature.Config> implements LearnerRoutes.OptIn {
    protected LateClickSignature(MutationSlot slot) {
      super(slot);
    }

    @LearnerOnly(Actor.PLAYER)
    @Handle(priority = EventPriority.MONITOR)
    public void use(PlayerInteractEvent event) {
    }
  }

  private record Failure(Object owner, AdaptEvent event, Throwable error) {
  }

  private final List<Failure> failures = new ArrayList<>();
  private AdaptEventBus bus;
  private ComponentRegistrar registrar;
  private AdaptCore core;

  @BeforeEach
  void setUp() {
    core = TestCores.install();
    bus = new AdaptEventBus((owner, event, error) -> failures.add(new Failure(owner, event, error)));
    registrar = new ComponentRegistrar(bus);
  }

  @AfterEach
  void tearDown() {
    registrar.unregisterAll();
    TestCores.clear();
    AbilityCheckTelemetry.clear();
    InteractAdaptation.HITS.set(0);
    RawInteractAdaptation.HITS.set(0);
    MoveAdaptationListener.HITS.set(0);
    ExemptMoveAdaptationListener.HITS.set(0);
    assertTrue(failures.isEmpty(), failures::toString);
  }

  private static HandlerMethod handler(Class<?> type, String name) {
    for (HandlerMethod method : AnnotatedHandlers.of(type)) {
      if (method.method().getName().equals(name)) {
        return method;
      }
    }
    throw new AssertionError(type.getName() + "#" + name);
  }

  private static PlayerInteractEvent airClick() {
    return new PlayerInteractEvent(mock(PlayerRef.class), InteractAction.LEFT_CLICK_AIR, null, null, null, null, null,
        UseResult.DENY, UseResult.DEFAULT);
  }

  private static PlayerInteractEvent blockClick() {
    PlayerRef player = mock(PlayerRef.class);
    when(player.uuid()).thenReturn(UUID.randomUUID());
    return new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, null, null,
        mock(BlockRef.class), null, null, UseResult.DEFAULT, UseResult.DEFAULT);
  }

  private static PlayerMoveEvent move(PlayerRef player) {
    WorldRef world = mock(WorldRef.class);
    return new PlayerMoveEvent(player, new Loc(world, 0, 64, 0, 0F, 0F), new Loc(world, 0, 64, 1, 0F, 0F));
  }

  private static PlayerRef learner(UUID playerId) {
    PlayerRef player = mock(PlayerRef.class);
    lenient().when(player.uuid()).thenReturn(playerId);
    return player;
  }

  private AdaptServer installServer() {
    AdaptServer server = mock(AdaptServer.class);
    TestCores.setField(core, "adaptServer", server);
    return server;
  }

  @Test
  @DisplayName("the bus dispatches to a public handler method")
  void publicDispatch() {
    PublicListener l = new PublicListener();
    assertTrue(registrar.register(l));
    bus.post(new TestEvent());
    assertEquals(1, l.hits.get());
    assertTrue(failures.isEmpty());
  }

  @Test
  @DisplayName("the bus dispatches to a private handler method")
  void privateDispatch() {
    PrivateListener l = new PrivateListener();
    assertTrue(registrar.register(l));
    bus.post(new TestEvent());
    assertEquals(1, l.hits.get());
    assertTrue(failures.isEmpty());
  }

  @Test
  @DisplayName("component registration records complete adaptation handler execution")
  void adaptationExecutionMeasured() {
    MeasuredAdaptationListener listener = mock(MeasuredAdaptationListener.class, CALLS_REAL_METHODS);
    assertTrue(registrar.register(listener));

    bus.post(new TestEvent());

    AbilityCheckTelemetry.AbilitySnapshot snapshot = AbilityCheckTelemetry
        .abilitySnapshots(System.currentTimeMillis())
        .get("adapt:measured-listener");
    assertEquals(1L, snapshot.executionOps());
    assertTrue(snapshot.executionTimingMillis() > 0D);
  }

  @Test
  @DisplayName("the bus never delivers events of the wrong type")
  void typeMismatchSkipped() {
    PublicListener l = new PublicListener();
    registrar.register(l);
    bus.post(new OtherEvent());
    assertEquals(0, l.hits.get());
  }

  @Test
  @DisplayName("handler exceptions go to the bus error handler")
  void exceptionWrapped() {
    ThrowingListener l = new ThrowingListener();
    registrar.register(l);
    TestEvent event = new TestEvent();

    bus.post(event);

    assertEquals(1, failures.size());
    Failure failure = failures.getFirst();
    assertSame(l, failure.owner());
    assertSame(event, failure.event());
    IllegalStateException error = assertInstanceOf(IllegalStateException.class, failure.error());
    assertEquals("boom", error.getMessage());
    failures.clear();
  }

  @Test
  @DisplayName("interaction validity gate delivers born-denied air clicks")
  void gateDeliversAirClicks() {
    registrar.register(mock(InteractAdaptation.class, CALLS_REAL_METHODS));
    PlayerInteractEvent event = airClick();
    assertEquals(UseResult.DENY, event.useBlock());
    assertTrue(event.isCancelled());
    bus.post(event);
    assertEquals(1, InteractAdaptation.HITS.get());
  }

  @Test
  @DisplayName("interaction validity gate skips plugin-cancelled air clicks")
  void gateSkipsCancelledAirClicks() {
    registrar.register(mock(InteractAdaptation.class, CALLS_REAL_METHODS));
    PlayerInteractEvent event = airClick();
    event.setCancelled(true);
    assertEquals(UseResult.DENY, event.useItem());
    bus.post(event);
    assertEquals(0, InteractAdaptation.HITS.get());
  }

  @Test
  @DisplayName("interaction validity gate delivers allowed block clicks")
  void gateDeliversAllowedBlockClicks() {
    registrar.register(mock(InteractAdaptation.class, CALLS_REAL_METHODS));
    bus.post(blockClick());
    assertEquals(1, InteractAdaptation.HITS.get());
  }

  @Test
  @DisplayName("interaction validity gate skips vetoed block clicks")
  void gateSkipsVetoedBlockClicks() {
    registrar.register(mock(InteractAdaptation.class, CALLS_REAL_METHODS));
    PlayerInteractEvent event = blockClick();
    event.setCancelled(true);
    bus.post(event);
    assertEquals(0, InteractAdaptation.HITS.get());
  }

  @Test
  @DisplayName("ReceiveCancelledEvents interact handler delivers vetoed block clicks")
  void unenforcedDeliversVetoedBlockClicks() {
    registrar.register(mock(RawInteractAdaptation.class, CALLS_REAL_METHODS));
    PlayerInteractEvent event = blockClick();
    event.setUseBlock(UseResult.DENY);
    bus.post(event);
    assertEquals(1, RawInteractAdaptation.HITS.get());
  }

  @Test
  @DisplayName("interact handlers register with ignoreCancelled=false")
  void interactRegistersWithoutIgnoreCancelled() {
    assertFalse(ComponentRegistrar.ignoresCancelled(handler(PolicyHandlers.class, "onInteract")));
  }

  @Test
  @DisplayName("component handlers of other cancellable events skip cancelled events")
  void cancellableForcedTrue() {
    HandlerMethod method = handler(PolicyHandlers.class, "onCancellable");
    assertFalse(method.ignoreCancelled());
    assertTrue(ComponentRegistrar.ignoresCancelled(method));
  }

  @Test
  @DisplayName("ReceiveCancelledEvents opts a cancellable handler into cancelled events")
  void receiveCancelledOptsOut() {
    assertFalse(ComponentRegistrar.ignoresCancelled(handler(PolicyHandlers.class, "onCancellableRaw")));
  }

  @Test
  @DisplayName("non-cancellable events use the Handle ignoreCancelled flag")
  void nonCancellableUsesAnnotation() {
    assertTrue(ComponentRegistrar.ignoresCancelled(handler(PolicyHandlers.class, "onPlain")));
  }

  @Test
  @DisplayName("interaction validity applies only to PlayerInteractEvent without ReceiveCancelledEvents")
  void enforcementScope() {
    assertTrue(ComponentRegistrar.enforcesInteractionValidity(handler(PolicyHandlers.class, "onInteract")));
    assertFalse(ComponentRegistrar.enforcesInteractionValidity(handler(PolicyHandlers.class, "onInteractRaw")));
    assertFalse(ComponentRegistrar.enforcesInteractionValidity(handler(PolicyHandlers.class, "onCancellable")));
  }

  @Test
  @DisplayName("learner gate applies to adaptation move handlers only")
  void learnerGateScope() {
    MoveAdaptationListener adaptation = mock(MoveAdaptationListener.class, CALLS_REAL_METHODS);
    ExemptMoveAdaptationListener exempt = mock(ExemptMoveAdaptationListener.class, CALLS_REAL_METHODS);
    MoveSkillListener skill = mock(MoveSkillListener.class, CALLS_REAL_METHODS);
    PublicListener plain = new PublicListener();

    assertTrue(ComponentRegistrar.gatesOnLearner(adaptation, handler(MoveAdaptationListener.class, "onMove")));
    assertFalse(ComponentRegistrar.gatesOnLearner(exempt, handler(ExemptMoveAdaptationListener.class, "onMove")));
    assertFalse(ComponentRegistrar.gatesOnLearner(skill, handler(MoveSkillListener.class, "onMove")));
    assertFalse(ComponentRegistrar.gatesOnLearner(plain, handler(PublicListener.class, "onTest")));
    assertFalse(ComponentRegistrar.gatesOnLearner(adaptation, handler(MeasuredAdaptationListener.class, "onTest")));
  }

  @Test
  void onlyMarkedHandlersRequireTheirOwnParticipantAndProjectilesKeepTheirObservers() {
    AdaptServer server = installServer();
    UUID holder = UUID.randomUUID();
    UUID other = UUID.randomUUID();
    PlayerRef learned = learner(holder);
    PlayerRef missing = learner(other);
    BoundSignature signature = mock(BoundSignature.class);
    when(signature.getId()).thenReturn(Id.adapt("combat-role"));
    MutationSlot slot = new MutationSlot(new SkillPair(Id.adapt("axes"), Id.adapt("blocking")), AbilitySlot.FIRST);
    when(signature.getSlot()).thenReturn(slot);
    when(server.learnerRoutes(holder)).thenReturn(new LearnerRoutes("adapt:combat-role"::equals));
    when(server.learnerRoutes(other)).thenReturn(new LearnerRoutes(name -> false));
    registrar.register(signature);

    EntityDamageByEntityEvent outgoing = bus.post(new EntityDamageByEntityEvent(missing, learned, learned,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 1D, false, null));
    verify(signature).strike(outgoing);
    verify(signature, never()).protect(outgoing);
    verify(signature).observe(outgoing);
    EntityDamageByEntityEvent incoming = bus.post(new EntityDamageByEntityEvent(learned, missing, missing,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 1D, false, null));
    verify(signature, never()).strike(incoming);
    verify(signature).protect(incoming);
    EntityDamageByEntityEvent arrow = bus.post(new EntityDamageByEntityEvent(missing, mock(ProjectileRef.class), learned,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 1D, false, null));
    verify(signature, never()).strike(arrow);
    verify(signature, never()).protect(arrow);
    verify(signature).observe(arrow);

    UUID lateHolder = UUID.randomUUID();
    String learnedSlot = slot.pair().child(slot.adaptationKey()).toString();
    when(server.learnerRoutes(lateHolder)).thenReturn(new LearnerRoutes(learnedSlot::equals));
    EntityDamageByEntityEvent late = bus.post(new EntityDamageByEntityEvent(learner(lateHolder), missing, missing,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 1D, false, null));
    verify(signature).protect(late);

    for (PlayerRef player : List.of(learned, missing)) {
      BlockBreakEvent broken = bus.post(new BlockBreakEvent(player, mock(BlockRef.class), true, 0));
      PlayerInteractEvent click = bus.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_AIR, null,
          null, null, null, null, UseResult.DENY, UseResult.DEFAULT));
      if (player == learned) {
        verify(signature).mine(broken);
        verify(signature).use(click);
      } else {
        verify(signature, never()).mine(broken);
        verify(signature, never()).use(click);
      }
    }
  }

  @Test
  void aSkippedLowerPriorityHandlerStillSettlesWhetherTheBlockWasWithheld() {
    AdaptServer server = installServer();
    BoundSignature early = mock(BoundSignature.class);
    when(early.getId()).thenReturn(Id.adapt("early-click"));
    when(early.getSlot()).thenReturn(
        new MutationSlot(new SkillPair(Id.adapt("axes"), Id.adapt("blocking")), AbilitySlot.FIRST));
    LateClickSignature late = mock(LateClickSignature.class);
    when(late.getId()).thenReturn(Id.adapt("late-click"));
    when(late.getSlot()).thenReturn(
        new MutationSlot(new SkillPair(Id.adapt("axes"), Id.adapt("rift")), AbilitySlot.FIRST));
    when(server.learnerRoutes(any())).thenAnswer(call -> new LearnerRoutes("adapt:late-click"::equals));
    registrar.register(early);
    AtomicReference<UseResult> change = new AtomicReference<>(UseResult.DENY);
    bus.register(this, PlayerInteractEvent.class, EventPriority.NORMAL, false,
        event -> event.setUseBlock(change.get()));
    registrar.register(late);

    PlayerInteractEvent taken = blockClick();
    for (EventPriority priority : EventPriority.values()) {
      bus.post(taken, priority);
    }
    verify(late, never()).use(any());
    verify(early, never()).use(any());

    PlayerInteractEvent withheld = blockClick();
    withheld.setUseBlock(UseResult.DENY);
    for (EventPriority priority : EventPriority.values()) {
      bus.post(withheld, priority);
    }
    verify(late).use(argThat(click -> click.blockWithheld() && click.dispatchId() == withheld.dispatchId()));

    change.set(UseResult.ALLOW);
    PlayerInteractEvent restored = blockClick();
    restored.setUseBlock(UseResult.DENY);
    bus.post(restored);
    verify(late).use(restored);
    verify(early, never()).use(any());
  }

  @Test
  void aVictimTaughtDuringAHitReceivesTheRestOfItAndNestedHitsUseTheirOwnRoles() {
    AdaptServer server = installServer();
    UUID attackerId = UUID.randomUUID();
    UUID victimId = UUID.randomUUID();
    Map<UUID, LearnerRoutes> routes = new HashMap<>();
    routes.put(attackerId, new LearnerRoutes(name -> false));
    routes.put(victimId, new LearnerRoutes(name -> false));
    when(server.learnerRoutes(any())).thenAnswer(call -> routes.get(call.<UUID>getArgument(0)));
    BoundSignature signature = mock(BoundSignature.class);
    when(signature.getId()).thenReturn(Id.adapt("combat-role"));
    when(signature.getSlot()).thenReturn(
        new MutationSlot(new SkillPair(Id.adapt("axes"), Id.adapt("blocking")), AbilitySlot.FIRST));
    registrar.register(signature);
    PlayerRef attacker = learner(attackerId);
    PlayerRef victim = learner(victimId);
    EntityDamageByEntityEvent outer = new EntityDamageByEntityEvent(victim, attacker, attacker,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 1D, false, null);
    EntityDamageByEntityEvent nested = new EntityDamageByEntityEvent(attacker, victim, victim,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 1D, false, null);
    bus.register(this, EntityDamageByEntityEvent.class, EventPriority.LOW, event -> {
      if (event == outer) {
        routes.put(victimId, new LearnerRoutes("adapt:combat-role"::equals)).invalidate();
        bus.post(nested);
      }
    });

    bus.post(outer);

    verify(signature).protect(outer);
    verify(signature, never()).strike(outer);
    verify(signature).strike(nested);
    verify(signature, never()).protect(nested);
  }

  @Test
  void twentyMovesWithOneOfAHundredAbilitiesOnlyCheckTheOtherNinetyNineOnce() {
    AdaptServer server = installServer();
    UUID id = UUID.randomUUID();
    AtomicInteger checks = new AtomicInteger();
    when(server.hasOnlineLearner(eq(id), anyString())).thenAnswer(call -> {
      checks.incrementAndGet();
      return "adapt:move-42".equals(call.getArgument(1));
    });
    LearnerRoutes routes = new LearnerRoutes(name -> server.hasOnlineLearner(id, name));
    when(server.learnerRoutes(id)).thenReturn(routes);
    for (int i = 0; i < 100; i++) {
      MoveAdaptationListener owner = mock(MoveAdaptationListener.class, CALLS_REAL_METHODS);
      when(owner.getId()).thenReturn(Id.adapt("move-" + i));
      registrar.register(owner);
    }
    PlayerRef player = learner(id);
    PlayerMoveEvent move = move(player);
    for (int i = 0; i < 20; i++) {
      bus.post(move);
    }
    assertEquals(20, MoveAdaptationListener.HITS.get());
    assertEquals(120, checks.get());
    bus.post(new PlayerJumpEvent(player, move.from()));
    bus.post(move, EventPriority.NORMAL);
    bus.post(new PlayerJumpEvent(player, move.from()));
    assertEquals(23, MoveAdaptationListener.HITS.get());
    assertEquals(223, checks.get());

    registrar.register(mock(ExemptMoveAdaptationListener.class, CALLS_REAL_METHODS));
    bus.post(move);
    assertEquals(24, MoveAdaptationListener.HITS.get());
    assertEquals(1, ExemptMoveAdaptationListener.HITS.get());
    assertEquals(324, checks.get());
  }

  @Test
  void learningDuringAPostTakesEffectImmediatelyAndNestedPostsUseTheirOwnPlayer() {
    AdaptServer server = installServer();
    UUID first = UUID.randomUUID();
    UUID second = UUID.randomUUID();
    LearnerRoutes before = new LearnerRoutes(name -> false);
    LearnerRoutes after = new LearnerRoutes(name -> true);
    when(server.learnerRoutes(first)).thenReturn(before, after);
    when(server.learnerRoutes(second)).thenReturn(new LearnerRoutes(name -> false));
    when(server.hasOnlineLearner(first, "adapt:gated-move-listener")).thenReturn(true);
    PlayerMoveEvent outer = move(learner(first));
    PlayerMoveEvent nested = move(learner(second));
    bus.register(this, PlayerMoveEvent.class, EventPriority.LOW, event -> {
      if (event == outer) {
        before.invalidate();
        bus.post(nested);
        assertSame(outer, AdaptEventBus.dispatching());
      }
    });
    registrar.register(mock(MoveAdaptationListener.class, CALLS_REAL_METHODS));
    bus.post(outer);
    assertEquals(1, MoveAdaptationListener.HITS.get());
    bus.post(outer, EventPriority.NORMAL);
    assertEquals(2, MoveAdaptationListener.HITS.get());
  }

  @Test
  @DisplayName("gated move handler is skipped for a player who has not learned the adaptation")
  void gatedMoveSkippedForNonLearner() {
    registrar.register(mock(MoveAdaptationListener.class, CALLS_REAL_METHODS));
    AdaptServer server = installServer();
    UUID playerId = UUID.randomUUID();
    when(server.hasOnlineLearner(playerId, "adapt:gated-move-listener")).thenReturn(false);

    bus.post(move(learner(playerId)));

    assertEquals(0, MoveAdaptationListener.HITS.get());
  }

  @Test
  @DisplayName("gated move handler runs for a player who has learned the adaptation")
  void gatedMoveDispatchedForLearner() {
    registrar.register(mock(MoveAdaptationListener.class, CALLS_REAL_METHODS));
    AdaptServer server = installServer();
    UUID playerId = UUID.randomUUID();
    when(server.hasOnlineLearner(playerId, "adapt:gated-move-listener")).thenReturn(true);

    bus.post(move(learner(playerId)));

    assertEquals(1, MoveAdaptationListener.HITS.get());
  }

  @Test
  @DisplayName("RunsWithoutLearnedAdaptation move handler runs for a non-learner")
  void exemptMoveDispatchedForNonLearner() {
    registrar.register(mock(ExemptMoveAdaptationListener.class, CALLS_REAL_METHODS));
    AdaptServer server = installServer();
    UUID playerId = UUID.randomUUID();
    lenient().when(server.hasOnlineLearner(playerId, "exempt-move-listener")).thenReturn(false);

    bus.post(move(learner(playerId)));

    assertEquals(1, ExemptMoveAdaptationListener.HITS.get());
  }

  @Test
  @DisplayName("learner gate fails open when the Adapt server is not ready")
  void gatedMoveDispatchedWithoutServer() {
    registrar.register(mock(MoveAdaptationListener.class, CALLS_REAL_METHODS));
    TestCores.setField(core, "adaptServer", null);

    bus.post(move(learner(UUID.randomUUID())));

    assertEquals(1, MoveAdaptationListener.HITS.get());
  }
}
