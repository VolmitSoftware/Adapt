package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.ItemSpawnEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class BarterMarksTest {
  private static final Id GOLD = Id.minecraft("gold_nugget");
  private static final Id QUARTZ = Id.minecraft("quartz");

  private final WorldRef world = mock(WorldRef.class);
  private final WorldRef elsewhere = mock(WorldRef.class);
  private final ContentComponent owner = mock(ContentComponent.class);
  private final PlayerRef broker = mock(PlayerRef.class);
  private final EntityRef piglin = mock(EntityRef.class);
  private final List<Runnable> scheduled = new ArrayList<>();
  private final List<Timeline> timelines = new ArrayList<>();
  private final List<Sent> sent = new ArrayList<>();
  private long now = 1_000L;
  private MockedStatic<AdaptApi> api;
  private MockedStatic<FxTimeline> timeline;
  private MockedStatic<Fx> fx;

  private record Sent(EntityRef at, FxCue cue) {
  }

  private static final class Timeline implements FxTimeline {
    private final EntityRef item;
    private Frame frame;
    private int duration = 20;
    private boolean cancelled;

    private Timeline(EntityRef item) {
      this.item = item;
    }

    @Override
    public FxTimeline duration(int ticks) {
      duration = ticks;
      return this;
    }

    @Override
    public FxTimeline priority(FxPriority priority) {
      return this;
    }

    @Override
    public FxTimeline cullRadius(double radius) {
      return this;
    }

    @Override
    public FxTimeline frame(Frame frame) {
      this.frame = frame;
      return this;
    }

    @Override
    public FxTimeline onComplete(Runnable completion) {
      return this;
    }

    @Override
    public void start() {
    }

    @Override
    public void cancel() {
      cancelled = true;
    }

    void tick(int tick) {
      if (!cancelled && tick < duration) {
        frame.render(mock(FxEmitter.class), tick, tick / (double) duration);
      }
    }
  }

  @BeforeEach
  void start() {
    BarterMarks.clear();
    BarterMarks.clock = () -> now;
    when(piglin.location()).thenReturn(new Loc(world, 0D, 64D, 0D));
    AdaptScheduler scheduler = mock(AdaptScheduler.class);
    when(scheduler.runAt(any(Loc.class), any(Runnable.class), anyLong())).thenAnswer(call -> {
      scheduled.add(call.getArgument(1));
      return true;
    });
    api = mockStatic(AdaptApi.class);
    api.when(AdaptApi::scheduler).thenReturn(scheduler);
    timeline = mockStatic(FxTimeline.class);
    timeline.when(() -> FxTimeline.follow(any(ContentComponent.class), any(EntityRef.class), any(FxKind.class), any()))
        .thenAnswer(call -> {
          Timeline made = new Timeline(call.getArgument(1));
          timelines.add(made);
          return made;
        });
    fx = mockStatic(Fx.class);
    fx.when(() -> Fx.cue(any(ContentComponent.class), any(EntityRef.class), any(FxCue.class), any(FxPriority.class),
        any(FxKind.class), any(), any())).thenAnswer(call -> {
          sent.add(new Sent(call.getArgument(1), call.getArgument(2)));
          return null;
        });
  }

  @AfterEach
  void stop() {
    fx.close();
    timeline.close();
    api.close();
    BarterMarks.clear();
    BarterMarks.clock = System::currentTimeMillis;
  }

  private static ItemRef stack(Id type, int amount) {
    ItemRef item = mock(ItemRef.class);
    when(item.type()).thenReturn(type);
    when(item.amount()).thenReturn(amount);
    return item;
  }

  private ItemEntityRef spawn(WorldRef in, double x, Id type, int amount, ContentComponent by) {
    ItemEntityRef item = mock(ItemEntityRef.class);
    ItemRef carried = stack(type, amount);
    when(item.item()).thenReturn(carried);
    when(item.isValid()).thenReturn(true);
    BarterMarks.spawned(by, new ItemSpawnEvent(item, new Loc(in, x, 64D, 0D)));
    return item;
  }

  private ItemEntityRef spawn(double x, Id type, int amount) {
    return spawn(world, x, type, amount, owner);
  }

  private static BarterMarks.Mark mark(ItemRef stack) {
    Consumer<FxEmitter> fallback = (FxEmitter emit) -> {
    };
    return new BarterMarks.Mark(stack, (ItemEntityRef item) -> FxArgs.EMPTY, fallback);
  }

  private void expect(BarterMarks.Mark... marks) {
    BarterMarks.expect(owner, piglin, broker, NetherDeclarations.Cues.BROKER_BONUS, List.of(marks));
  }

  private void resolve() {
    List<Runnable> due = new ArrayList<>(scheduled);
    scheduled.clear();
    due.forEach(Runnable::run);
  }

  @Test
  void marksTheLastMatchingSpawnNearThePiglin() {
    expect(mark(stack(GOLD, 9)));
    ItemEntityRef first = spawn(0.5D, GOLD, 9);
    ItemEntityRef bonus = spawn(1.0D, GOLD, 9);
    resolve();

    assertThat(timelines).hasSize(1);
    assertThat(timelines.get(0).item).isSameAs(bonus).isNotSameAs(first);
  }

  @Test
  void ignoresSpawnsTooFarAwayInAnotherWorldOrOfAnotherStack() {
    expect(mark(stack(GOLD, 9)));
    spawn(3.0D, GOLD, 9);
    spawn(elsewhere, 0D, GOLD, 9, owner);
    spawn(0.5D, GOLD, 8);
    spawn(0.5D, QUARTZ, 9);
    resolve();

    assertThat(scheduled).isEmpty();
    assertThat(timelines).isEmpty();
  }

  @Test
  void ignoresSpawnsAfterTheWindowAndOtherOwnersSpawns() {
    expect(mark(stack(GOLD, 9)));
    spawn(world, 0.5D, GOLD, 9, mock(ContentComponent.class));
    now += BarterMarks.WINDOW_MILLIS + 1L;
    spawn(0.5D, GOLD, 9);
    resolve();

    assertThat(timelines).isEmpty();
    assertThat(BarterMarks.open()).isZero();
  }

  @Test
  void marksAtMostTwoStacksPerBarter() {
    expect(mark(stack(GOLD, 9)), mark(stack(QUARTZ, 4)), mark(stack(Id.minecraft("string"), 3)));
    spawn(0.5D, GOLD, 9);
    spawn(0.5D, QUARTZ, 4);
    spawn(0.5D, Id.minecraft("string"), 3);
    resolve();

    assertThat(timelines).hasSize(2);
  }

  @Test
  void keepsAtMostEightBartersOpen() {
    for (int i = 0; i < 10; i++) {
      expect(mark(stack(GOLD, 9)));
    }

    assertThat(BarterMarks.open()).isEqualTo(BarterMarks.MAX_OPEN);
  }

  @Test
  void sendsTheCueOnceWhenTheItemLandsNeverInTheAir() {
    expect(mark(stack(GOLD, 9)));
    ItemEntityRef bonus = spawn(0.5D, GOLD, 9);
    resolve();
    Timeline follow = timelines.get(0);

    for (int tick = 0; tick < 4; tick++) {
      follow.tick(tick);
    }
    assertThat(sent).isEmpty();
    when(bonus.isOnGround()).thenReturn(true);
    follow.tick(4);
    follow.tick(5);

    assertThat(sent).hasSize(1);
    assertThat(sent.get(0).at()).isSameAs(bonus);
    assertThat(sent.get(0).cue().id()).isEqualTo(NetherDeclarations.Cues.BROKER_BONUS);
    assertThat(follow.cancelled).isTrue();
  }

  @Test
  void sendsTheCueAtFrameTwelveForAnItemStillInTheAir() {
    expect(mark(stack(GOLD, 9)));
    spawn(0.5D, GOLD, 9);
    resolve();
    Timeline follow = timelines.get(0);

    for (int tick = 0; tick < BarterMarks.SETTLE_TICKS; tick++) {
      follow.tick(tick);
    }
    assertThat(sent).isEmpty();
    follow.tick(BarterMarks.SETTLE_TICKS);

    assertThat(sent).hasSize(1);
  }
}
