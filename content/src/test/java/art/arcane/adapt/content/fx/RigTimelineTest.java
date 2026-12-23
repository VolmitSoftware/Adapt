package art.arcane.adapt.content.fx;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.SchedulerForwarding;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.RigTimeline;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.viewer.ViewerHost;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.util.common.scheduling.Tasks;
import art.arcane.adapt.util.config.TomlCodec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Rig timelines on a fake world: poses go out every step with the client easing over the step, a hold stops the clock
 * until it is met, a cancelled timeline hands its parts on without a jump, easing stretches under load up to twice the
 * step, and every display is removed when the timeline finishes, is cancelled or loses its entity or world.
 */
class RigTimelineTest {
  private final List<DisplayRef> displays = new ArrayList<>();
  private final Map<DisplayRef, Transform> standing = new HashMap<>();
  private final Map<DisplayRef, List<Push>> pushes = new HashMap<>();
  private final Map<DisplayRef, Integer> easing = new HashMap<>();
  private final PriorityQueue<Timed> queue = new PriorityQueue<>();
  private WorldRef world;
  private PlayerRef player;
  private Skill<?> owner;
  private long tickMillis = 50L;
  private long millis;
  private int now;
  private int order;

  @BeforeEach
  void install() {
    AdaptCore core = TestCores.install();
    ItemOps ops = mock(ItemOps.class);
    when(ops.blockState(any(Id.class))).thenReturn(mock(BlockStateRef.class));
    when(core.getPlatform().host().items()).thenReturn(ops);
    TestCores.setField(core, "systemClock", new AdaptClock() {
      @Override
      public long millis() {
        return millis;
      }

      @Override
      public long tick() {
        return now;
      }
    });
    world = mock(WorldRef.class);
    when(world.uid()).thenReturn(UUID.randomUUID());
    when(world.isLoaded()).thenReturn(true);
    player = mock(PlayerRef.class);
    when(player.uuid()).thenReturn(UUID.randomUUID());
    when(player.location()).thenReturn(new Loc(world, 0D, 64D, 0D, 0F, 0F));
    when(player.world()).thenReturn(world);
    when(player.isOnline()).thenReturn(true);
    when(player.isValid()).thenReturn(true);
    when(world.players()).thenReturn(List.of(player));
    when(world.spawnBlockDisplay(any(Loc.class), any(BlockStateRef.class), any())).thenAnswer(call ->
        spawned(mock(BlockDisplayRef.class), call.<Consumer<BlockDisplayRef>>getArgument(2)));
    owner = mock(Skill.class);
    when(owner.getId()).thenReturn(Id.adapt("test"));
    when(owner.getColor()).thenReturn(Rgb.of(0xAA2222));
    when(owner.areParticlesEnabled()).thenReturn(true);
  }

  @AfterEach
  void clear() {
    DisplayRig.closeAll();
    TestCores.clear();
  }

  @Test
  void keysGoOutEveryStepEasedOverTheStepAndTheRigClosesOnceTheLastArrives() throws Exception {
    AtomicBoolean finished = new AtomicBoolean();
    run(() -> {
      DisplayRig rig = open(40);
      DisplayRef part = part(rig, Transform.IDENTITY);
      RigTimeline timeline = RigTimeline.on(rig);
      timeline.track(part).move(8, new Vec3(0D, 4D, 0D), Ease.LINEAR);
      timeline.onFinish(() -> finished.set(true)).start();
      runUntil(10);
      assertThat(rig.closed()).isFalse();
      assertThat(pushes.get(part)).extracting(Push::tick).containsExactly(2, 4, 6, 8);
      assertThat(pushes.get(part)).extracting(Push::ease).containsOnly(2);
      assertThat(pushes.get(part)).extracting((Push push) -> push.pose().translation().y()).containsExactly(1D, 2D, 3D, 4D);
      runUntil(11);
      assertThat(rig.closed()).isTrue();
    });

    assertThat(finished).isTrue();
    verify(displays.get(0)).remove();
  }

  @Test
  void eachKeyMovesAlongItsOwnEaseAndKindsRunApart() throws Exception {
    run(() -> {
      DisplayRig rig = open(60);
      DisplayRef part = part(rig, Transform.IDENTITY);
      RigTimeline timeline = RigTimeline.on(rig);
      Quat half = Quat.axisAngle(0F, 1F, 0F, (float) Math.PI);
      timeline.track(part).scale(20, new Vec3(2D, 2D, 2D), Ease.OUT_BACK).turn(10, half, Ease.SMOOTH);
      timeline.start();
      runUntil(30);
    });

    List<Push> sent = pushes.get(displays.get(0));
    double widest = sent.stream().mapToDouble((Push push) -> push.pose().scale().x()).max().orElse(0D);
    assertThat(widest).isGreaterThan(2D);
    assertThat(sent.get(sent.size() - 1).pose().scale().x()).isCloseTo(2D, within(1.0E-9D));
    Push turned = sent.stream().filter((Push push) -> push.tick() == 10).findFirst().orElseThrow();
    assertThat(Math.abs(turned.pose().leftRotation().w())).isLessThan(1.0E-3F);
    assertThat(turned.pose().translation()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void cuesRunOnTheirTick() throws Exception {
    List<Integer> heard = new ArrayList<>();
    run(() -> {
      DisplayRig rig = open(40);
      RigTimeline timeline = RigTimeline.on(rig);
      timeline.track(part(rig, Transform.IDENTITY)).move(10, Vec3.UP, Ease.LINEAR);
      timeline.at(3, () -> heard.add(now)).at(7, () -> heard.add(now)).at(7, () -> heard.add(-now)).start();
      runUntil(20);
    });

    assertThat(heard).containsExactly(3, 7, -7);
  }

  @Test
  void aHoldStopsTheClockUntilItIsMetThenPlayContinues() throws Exception {
    AtomicBoolean open = new AtomicBoolean();
    run(() -> {
      DisplayRig rig = open(200);
      DisplayRef part = part(rig, Transform.IDENTITY);
      RigTimeline timeline = RigTimeline.on(rig);
      timeline.track(part).move(8, new Vec3(0D, 8D, 0D), Ease.LINEAR);
      timeline.hold(4, open::get).start();
      runUntil(60);
      assertThat(timeline.holding()).isTrue();
      assertThat(timeline.tick()).isEqualTo(4);
      assertThat(pushes.get(part)).extracting(Push::tick).containsExactly(2, 4);
      assertThat(rig.closed()).isFalse();
      open.set(true);
      runUntil(80);
      assertThat(timeline.holding()).isFalse();
      assertThat(rig.closed()).isTrue();
    });

    List<Push> sent = pushes.get(displays.get(0));
    assertThat(sent).extracting((Push push) -> push.pose().translation().y()).containsExactly(2D, 4D, 6D, 8D);
    assertThat(sent.get(2).tick()).isGreaterThan(60);
    assertThat(sent.get(2).ease()).isEqualTo(2);
  }

  @Test
  void aHoldOnAFutureReleasesWhenItCompletes() throws Exception {
    CompletableFuture<String> checkpoint = new CompletableFuture<>();
    run(() -> {
      DisplayRig rig = open(200);
      RigTimeline timeline = RigTimeline.on(rig);
      timeline.track(part(rig, Transform.IDENTITY)).move(6, Vec3.UP, Ease.LINEAR);
      timeline.hold(2, checkpoint).start();
      runUntil(30);
      assertThat(timeline.holding()).isTrue();
      checkpoint.complete("saved");
      runUntil(60);
      assertThat(rig.closed()).isTrue();
    });
  }

  @Test
  void cancellingIntoAnotherTimelineStartsItWhereThePartsStand() throws Exception {
    run(() -> {
      DisplayRig rig = open(200);
      DisplayRef part = part(rig, Transform.IDENTITY);
      RigTimeline closing = RigTimeline.on(rig);
      closing.track(part).move(16, new Vec3(0D, 8D, 0D), Ease.LINEAR).scale(16, new Vec3(3D, 3D, 3D), Ease.SMOOTH);
      RigTimeline abort = RigTimeline.on(rig);
      RigTimeline.Track back = abort.track(part).pose(6, Transform.IDENTITY, Ease.OUT_CUBIC);
      closing.start();
      runUntil(7);
      Transform last = standing.get(part);
      closing.cancelInto(abort);
      assertThat(back.at(0)).isEqualTo(last);
      int before = pushes.get(part).size();
      runUntil(40);
      List<Push> after = pushes.get(part).subList(before, pushes.get(part).size());
      assertThat(after.get(0).tick()).isEqualTo(9);
      assertThat(after.get(0).ease()).isEqualTo(2);
      assertThat(after.get(after.size() - 1).pose()).isEqualTo(Transform.IDENTITY);
      assertThat(closing.running()).isFalse();
      assertThat(rig.closed()).isTrue();
    });

    assertThat(displays).hasSize(1);
    verify(displays.get(0)).remove();
  }

  @Test
  void easingStretchesToTheMeasuredTickLengthAndStopsAtTwiceTheStep() throws Exception {
    run(() -> {
      DisplayRig rig = open(100);
      DisplayRef part = part(rig, Transform.IDENTITY);
      RigTimeline timeline = RigTimeline.on(rig);
      timeline.track(part).move(30, Vec3.UP, Ease.LINEAR);
      timeline.start();
      runUntil(10);
      tickMillis = 70L;
      runUntil(20);
      tickMillis = 400L;
      runUntil(28);
    });

    List<Push> sent = pushes.get(displays.get(0));
    assertThat(sent).filteredOn((Push push) -> push.tick() <= 10).extracting(Push::ease).containsOnly(2);
    assertThat(sent).filteredOn((Push push) -> push.tick() > 10 && push.tick() <= 20).extracting(Push::ease).containsOnly(3);
    assertThat(sent).filteredOn((Push push) -> push.tick() > 20).extracting(Push::ease).containsOnly(4);
  }

  @Test
  void cancellingRemovesEveryPartAtOnce() throws Exception {
    run(() -> {
      DisplayRig rig = open(100);
      RigTimeline timeline = RigTimeline.on(rig);
      timeline.track(part(rig, Transform.IDENTITY)).move(20, Vec3.UP, Ease.LINEAR);
      timeline.track(part(rig, Transform.IDENTITY)).move(20, Vec3.UP, Ease.LINEAR);
      timeline.start();
      runUntil(5);
      timeline.cancel();
      assertThat(timeline.running()).isFalse();
    });

    for (DisplayRef display : displays) {
      verify(display).remove();
    }
  }

  @Test
  void theTimelineEndsAndRemovesItsPartsWhenItsEntityGoesAway() throws Exception {
    EntityRef golem = mock(EntityRef.class);
    when(golem.isValid()).thenReturn(true);
    when(golem.world()).thenReturn(world);
    AtomicBoolean finished = new AtomicBoolean();
    run(() -> {
      DisplayRig rig = open(100);
      RigTimeline timeline = RigTimeline.on(rig).follow(golem).onFinish(() -> finished.set(true));
      timeline.track(part(rig, Transform.IDENTITY)).move(40, Vec3.UP, Ease.LINEAR);
      timeline.start();
      runUntil(6);
      when(golem.isValid()).thenReturn(false);
      runUntil(8);
      assertThat(rig.closed()).isTrue();
    });

    assertThat(finished).isFalse();
    verify(displays.get(0)).remove();
  }

  @Test
  void theTimelineEndsWhenItsWorldUnloads() throws Exception {
    run(() -> {
      DisplayRig rig = open(100);
      RigTimeline timeline = RigTimeline.on(rig);
      timeline.track(part(rig, Transform.IDENTITY)).move(40, Vec3.UP, Ease.LINEAR);
      timeline.start();
      runUntil(4);
      when(world.isLoaded()).thenReturn(false);
      runUntil(6);
      assertThat(timeline.running()).isFalse();
      assertThat(rig.closed()).isTrue();
    });
  }

  @Test
  void theTimelineEndsWhenItsPartsAreGone() throws Exception {
    AtomicInteger sent = new AtomicInteger();
    run(() -> {
      DisplayRig rig = open(100);
      DisplayRef part = part(rig, Transform.IDENTITY);
      RigTimeline timeline = RigTimeline.on(rig);
      timeline.track(part).move(40, Vec3.UP, Ease.LINEAR);
      timeline.start();
      runUntil(4);
      sent.set(pushes.get(part).size());
      when(part.isValid()).thenReturn(false);
      runUntil(20);
      assertThat(rig.closed()).isTrue();
      assertThat(pushes.get(part)).hasSize(sent.get());
    });
  }

  @Test
  void closingEveryRigAtShutdownStopsTheTimeline() throws Exception {
    run(() -> {
      DisplayRig rig = open(100);
      DisplayRef part = part(rig, Transform.IDENTITY);
      RigTimeline timeline = RigTimeline.on(rig);
      timeline.track(part).move(40, Vec3.UP, Ease.LINEAR);
      timeline.start();
      runUntil(4);
      DisplayRig.closeAll();
      assertThat(timeline.running()).isFalse();
      runUntil(60);
      assertThat(DisplayRig.live()).isZero();
    });

    verify(displays.get(0)).remove();
    verify(displays.get(0), never()).setInterpolationDuration(5);
  }

  @Test
  void pawPrintsReachClientsWithTheirOwnEffectsOnlyWhenEveryViewerIsAsked() throws Exception {
    Loc at = new Loc(world, 0D, 64D, 0D, 0F, 0F);
    run(() -> {
      try (MockedStatic<DisplayRig> rigs = mockStatic(DisplayRig.class, CALLS_REAL_METHODS)) {
        rigs.when(() -> DisplayRig.drawsCues(any(PlayerRef.class))).thenReturn(true);
        ViewerHost viewers = AdaptCore.get().getPlatform().viewers();
        NatureLooks.pawsRig(owner, at, 0.5D, 1D, 16, FxKind.FUNCTIONAL, player);
        assertThat(displays).isNotEmpty();
        verify(viewers, never()).showEntity(any(PlayerRef.class), any(DisplayRef.class));

        displays.clear();
        NatureLooks.pawsRig(owner, at, 0.5D, 1D, 16, FxKind.FUNCTIONAL, player, (PlayerRef viewer) -> true);
        assertThat(displays).isNotEmpty();
        for (DisplayRef part : displays) {
          verify(viewers).showEntity(player, part);
        }
      }
    });
  }

  private DisplayRig open(int lifetime) {
    DisplayRig rig = DisplayRig.open(owner, new Loc(world, 0D, 64D, 0D, 0F, 0F), 48D, lifetime, FxKind.AESTHETIC, player,
        (PlayerRef viewer) -> true);
    assertThat(rig).isNotNull();
    return rig;
  }

  private DisplayRef part(DisplayRig rig, Transform pose) {
    return rig.block(Id.minecraft("stone"), pose, null);
  }

  private <T extends DisplayRef> T spawned(T display, Consumer<T> prepare) {
    when(display.isValid()).thenReturn(true);
    when(display.data()).thenReturn(mock(DataHolder.class));
    when(display.transform()).thenAnswer(call -> standing.get(display));
    doAnswer(call -> {
      easing.put(display, call.getArgument(0));
      return null;
    }).when(display).setInterpolationDuration(anyInt());
    doAnswer(call -> {
      Transform pose = call.getArgument(0);
      standing.put(display, pose);
      int ease = easing.getOrDefault(display, 0);
      if (ease > 0) {
        pushes.computeIfAbsent(display, (DisplayRef key) -> new ArrayList<>()).add(new Push(now, ease, pose));
      }
      return null;
    }).when(display).setTransform(any(Transform.class));
    prepare.accept(display);
    displays.add(display);
    return display;
  }

  private void runUntil(int tick) {
    while (!queue.isEmpty() && queue.peek().at() <= tick) {
      Timed next = queue.poll();
      millis += (next.at() - now) * tickMillis;
      now = next.at();
      next.task().run();
    }
    millis += Math.max(0, tick - now) * tickMillis;
    now = Math.max(now, tick);
  }

  private void run(Runnable body) throws Exception {
    AdaptConfig config = TomlCodec.fromToml("", AdaptConfig.class);
    try (MockedStatic<AdaptConfig> configuration = mockStatic(AdaptConfig.class);
         MockedStatic<Tasks> scheduling = SchedulerForwarding.mockTasks()) {
      configuration.when(AdaptConfig::get).thenReturn(config);
      scheduling.when(() -> Tasks.runEntity(any(EntityRef.class), any(Runnable.class))).thenAnswer(call -> {
        call.<Runnable>getArgument(1).run();
        return true;
      });
      scheduling.when(() -> Tasks.runAt(any(Loc.class), any(Runnable.class), anyInt())).thenAnswer(call -> {
        queue.add(new Timed(now + Math.max(1, call.<Integer>getArgument(2)), order++, call.getArgument(1)));
        return true;
      });
      body.run();
    }
  }

  private record Push(int tick, int ease, Transform pose) {
  }

  private record Timed(int at, int order, Runnable task) implements Comparable<Timed> {
    @Override
    public int compareTo(Timed other) {
      return at != other.at ? Integer.compare(at, other.at) : Integer.compare(order, other.order);
    }
  }
}
