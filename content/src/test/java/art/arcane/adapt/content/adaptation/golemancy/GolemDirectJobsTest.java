package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.AdaptPlatform;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GolemDirectJobsTest {
  private static final UUID OWNER = UUID.randomUUID();
  private final Deque<Runnable> ticks = new ArrayDeque<>();
  private final WorldRef world = mock(WorldRef.class);
  private MockedStatic<AdaptApi> api;
  private MockedStatic<GolemancyRuntime> runtime;
  private GolemHandle golem;
  private MobRef body;
  private GolemBrain brain;
  private PlayerRef owner;

  @BeforeEach
  void setUp() {
    AdaptScheduler scheduler = mock(AdaptScheduler.class);
    when(scheduler.runEntity(any(EntityRef.class), any(Runnable.class), anyLong(), any(Runnable.class))).thenAnswer(invocation -> {
      ticks.add(invocation.getArgument(1));
      return true;
    });
    AdaptPlatform platform = mock(AdaptPlatform.class, RETURNS_DEEP_STUBS);
    owner = mock(PlayerRef.class);
    when(owner.isOnline()).thenReturn(true);
    when(owner.location()).thenReturn(new Loc(world, 0D, 64D, 0D));
    when(platform.host().player(OWNER)).thenReturn(owner);
    api = mockStatic(AdaptApi.class, CALLS_REAL_METHODS);
    api.when(AdaptApi::scheduler).thenReturn(scheduler);
    api.when(AdaptApi::platform).thenReturn(platform);
    when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
    body = mock(MobRef.class);
    when(body.isValid()).thenReturn(true);
    when(body.location()).thenReturn(new Loc(world, 0D, 64D, 0D));
    golem = mock(GolemHandle.class);
    when(golem.id()).thenReturn(UUID.randomUUID());
    when(golem.owner()).thenReturn(OWNER);
    when(golem.entity()).thenReturn(body);
    brain = mock(GolemBrain.class);
    runtime = mockStatic(GolemancyRuntime.class);
    runtime.when(() -> GolemancyRuntime.brain(body)).thenReturn(java.util.Optional.of(brain));
  }

  @AfterEach
  void tearDown() {
    runtime.close();
    api.close();
  }

  @Test
  void driveActsOnEachCellInReachThenReleasesTheBrain() {
    List<BlockRef> cells = new ArrayList<>(List.of(cell(1, 64, 0), cell(0, 64, 1)));
    List<BlockRef> acted = new ArrayList<>();
    AtomicInteger finished = new AtomicInteger();

    boolean started = GolemDirectJobs.drive(golem, job(cells, acted, finished));
    assertThat(GolemDirectJobs.driving(golem)).isTrue();
    assertThat(GolemDirectJobs.drive(golem, job(new ArrayList<>(), new ArrayList<>(), new AtomicInteger()))).isFalse();
    runAll();

    assertThat(started).isTrue();
    assertThat(acted).hasSize(2);
    assertThat(finished).hasValue(1);
    assertThat(GolemDirectJobs.driving(golem)).isFalse();
    InOrder order = inOrder(brain);
    order.verify(brain).holdNavigation(true);
    order.verify(brain).holdNavigation(false);
  }

  @Test
  void driveEndsWithoutLoadingChunksOrWhenTheOwnerLeaves() {
    when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(false);
    List<BlockRef> acted = new ArrayList<>();
    AtomicInteger finished = new AtomicInteger();

    GolemDirectJobs.drive(golem, job(new ArrayList<>(List.of(cell(1, 64, 0))), acted, finished));
    runAll();

    assertThat(acted).isEmpty();
    assertThat(finished).hasValue(1);
    when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
    when(owner.location()).thenReturn(new Loc(world, 100D, 64D, 0D));
    GolemDirectJobs.drive(golem, job(new ArrayList<>(List.of(cell(1, 64, 0))), acted, finished));
    runAll();
    assertThat(acted).isEmpty();
    assertThat(finished).hasValue(2);
  }

  @Test
  void driveGivesUpOnACellThatStaysOutOfReach() {
    List<BlockRef> acted = new ArrayList<>();
    AtomicInteger finished = new AtomicInteger();

    GolemDirectJobs.drive(golem, job(new ArrayList<>(List.of(cell(20, 64, 0))), acted, finished));
    int steps = runAll();

    assertThat(acted).isEmpty();
    assertThat(finished).hasValue(1);
    assertThat(steps).isEqualTo(GolemDirectJobs.STUCK_STEPS + 1);
    verify(brain).holdNavigation(false);
  }

  private int runAll() {
    int steps = 0;
    while (!ticks.isEmpty()) {
      ticks.poll().run();
      steps++;
    }
    return steps;
  }

  private BlockRef cell(int x, int y, int z) {
    BlockRef block = mock(BlockRef.class, CALLS_REAL_METHODS);
    when(block.world()).thenReturn(world);
    when(block.pos()).thenReturn(new BlockPos(x, y, z));
    when(block.location()).thenReturn(new Loc(world, x, y, z));
    return block;
  }

  private static GolemDirectJobs.GolemDirectJob job(List<BlockRef> cells, List<BlockRef> acted, AtomicInteger finished) {
    return new GolemDirectJobs.GolemDirectJob() {
      @Override
      public @Nullable BlockRef next(GolemHandle golem) {
        return cells.isEmpty() ? null : cells.remove(0);
      }

      @Override
      public void act(GolemHandle golem, BlockRef cell) {
        acted.add(cell);
      }

      @Override
      public void finished(GolemHandle golem) {
        finished.incrementAndGet();
      }
    };
  }
}
